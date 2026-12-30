package com.abhijeetydv.silobackend.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/**
 * Token-bucket rate-limiting filter protecting login, chat, and document upload endpoints.
 *
 * <p>Counters are stored in-memory in a bounded {@link ConcurrentHashMap} per single application
 * instance; they reset on application restart and are not shared across horizontally scaled
 * instances.
 *
 * <p>Client IP resolution for login uses {@code request.getRemoteAddr()} by default and only
 * inspects {@code X-Forwarded-For} (right-to-left, stripping trusted proxies) when the immediate
 * peer {@code remoteAddr} is explicitly listed in {@code silo.rate-limit.trusted-proxies}.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String CHAT_PATH = "/api/chat";
    private static final String CHAT_STREAM_PATH = "/api/chat/stream";
    private static final String UPLOAD_PATH = "/api/docs/upload";
    private static final String RATE_LIMIT_BODY = "{\"message\": \"Too many requests. Please try again later.\"}";

    private final boolean enabled;
    private final long loginCapacity;
    private final long loginRefillMinutes;
    private final long chatCapacity;
    private final long chatRefillMinutes;
    private final long uploadCapacity;
    private final long uploadRefillMinutes;
    private final Set<String> trustedProxies;
    private final int maxBuckets;
    private final long bucketTtlNanos;
    private final LongSupplier nanoClock;

    private final ConcurrentHashMap<String, BucketEntry> buckets = new ConcurrentHashMap<>();

    @Autowired
    public RateLimitFilter(
            @Value("${silo.rate-limit.enabled:true}") boolean enabled,
            @Value("${silo.rate-limit.login-capacity:10}") long loginCapacity,
            @Value("${silo.rate-limit.login-refill-minutes:1}") long loginRefillMinutes,
            @Value("${silo.rate-limit.chat-capacity:20}") long chatCapacity,
            @Value("${silo.rate-limit.chat-refill-minutes:1}") long chatRefillMinutes,
            @Value("${silo.rate-limit.upload-capacity:10}") long uploadCapacity,
            @Value("${silo.rate-limit.upload-refill-minutes:1}") long uploadRefillMinutes,
            @Value("${silo.rate-limit.trusted-proxies:}") String trustedProxies,
            @Value("${silo.rate-limit.max-buckets:10000}") int maxBuckets,
            @Value("${silo.rate-limit.bucket-ttl-minutes:15}") long bucketTtlMinutes) {
        this(enabled, loginCapacity, loginRefillMinutes, chatCapacity, chatRefillMinutes,
                uploadCapacity, uploadRefillMinutes, trustedProxies, maxBuckets, bucketTtlMinutes,
                System::nanoTime);
    }

    RateLimitFilter(
            boolean enabled,
            long loginCapacity,
            long loginRefillMinutes,
            long chatCapacity,
            long chatRefillMinutes,
            long uploadCapacity,
            long uploadRefillMinutes,
            String trustedProxies,
            int maxBuckets,
            long bucketTtlMinutes,
            LongSupplier nanoClock) {
        this.enabled = enabled;
        this.loginCapacity = loginCapacity;
        this.loginRefillMinutes = loginRefillMinutes;
        this.chatCapacity = chatCapacity;
        this.chatRefillMinutes = chatRefillMinutes;
        this.uploadCapacity = uploadCapacity;
        this.uploadRefillMinutes = uploadRefillMinutes;
        this.trustedProxies = parseTrustedProxies(trustedProxies);
        this.maxBuckets = Math.max(1, maxBuckets);
        this.bucketTtlNanos = TimeUnit.MINUTES.toNanos(Math.max(1L, bucketTtlMinutes));
        this.nanoClock = nanoClock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        if (!enabled || !"POST".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        Bucket bucket = resolveBucket(path, request);
        if (bucket == null) {
            filterChain.doFilter(request, response);
            return;
        }

        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            filterChain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = Math.max(1L, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.getWriter().write(RATE_LIMIT_BODY);
    }

    int currentBucketCount() {
        return buckets.size();
    }

    private Bucket resolveBucket(String path, HttpServletRequest request) {
        if (LOGIN_PATH.equals(path)) {
            String key = "login:" + resolveClientIp(request);
            return getOrCreateBucket(key, loginCapacity, loginRefillMinutes);
        }

        if (CHAT_PATH.equals(path) || CHAT_STREAM_PATH.equals(path)) {
            String username = extractAuthenticatedUsername();
            if (username == null) {
                return null;
            }
            String key = "chat:" + username;
            return getOrCreateBucket(key, chatCapacity, chatRefillMinutes);
        }

        if (UPLOAD_PATH.equals(path)) {
            String username = extractAuthenticatedUsername();
            if (username == null) {
                return null;
            }
            String key = "upload:" + username;
            return getOrCreateBucket(key, uploadCapacity, uploadRefillMinutes);
        }

        return null;
    }

    private Bucket getOrCreateBucket(String key, long capacity, long refillMinutes) {
        long now = nanoClock.getAsLong();
        BucketEntry existing = buckets.get(key);
        if (existing != null && (now - existing.lastAccessNanos) < bucketTtlNanos) {
            existing.lastAccessNanos = now;
            return existing.bucket;
        }

        if (buckets.size() >= maxBuckets) {
            evictStaleOrOldestEntries(now);
        }

        BucketEntry created = buckets.compute(key, (ignored, current) -> {
            if (current != null && (now - current.lastAccessNanos) < bucketTtlNanos) {
                current.lastAccessNanos = now;
                return current;
            }
            return new BucketEntry(createBucket(capacity, refillMinutes), now);
        });
        return created.bucket;
    }

    private void evictStaleOrOldestEntries(long now) {
        buckets.entrySet().removeIf(entry -> (now - entry.getValue().lastAccessNanos) >= bucketTtlNanos);
        if (buckets.size() < maxBuckets) {
            return;
        }

        int toRemove = buckets.size() - maxBuckets + 1;
        List<String> oldestKeys = new ArrayList<>();
        buckets.entrySet().stream()
                .sorted(Comparator.comparingLong(e -> e.getValue().lastAccessNanos))
                .limit(toRemove)
                .map(java.util.Map.Entry::getKey)
                .forEach(oldestKeys::add);
        for (String key : oldestKeys) {
            buckets.remove(key);
        }
    }

    private static Bucket createBucket(long capacity, long refillMinutes) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(capacity)
                .refillGreedy(capacity, Duration.ofMinutes(refillMinutes))
                .build();
        return Bucket.builder()
                .addLimit(limit)
                .build();
    }

    String resolveClientIp(HttpServletRequest request) {
        String remoteAddr = normalizeIp(request.getRemoteAddr());
        if (remoteAddr == null) {
            return "unknown";
        }
        if (trustedProxies.isEmpty() || !trustedProxies.contains(remoteAddr)) {
            return remoteAddr;
        }

        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return remoteAddr;
        }

        String[] parts = forwardedFor.split(",");
        for (int i = parts.length - 1; i >= 0; i--) {
            String candidate = normalizeIp(parts[i]);
            if (candidate != null && !trustedProxies.contains(candidate)) {
                return candidate;
            }
        }
        return remoteAddr;
    }

    private static Set<String> parseTrustedProxies(String trustedProxies) {
        if (trustedProxies == null || trustedProxies.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(trustedProxies.split(","))
                .map(RateLimitFilter::normalizeIp)
                .filter(ip -> ip != null && !ip.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String normalizeIp(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String extractAuthenticatedUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        String name = authentication.getName();
        if (name == null || name.isBlank() || "anonymousUser".equals(name)) {
            return null;
        }
        return name;
    }

    private static final class BucketEntry {
        private final Bucket bucket;
        private volatile long lastAccessNanos;

        private BucketEntry(Bucket bucket, long lastAccessNanos) {
            this.bucket = bucket;
            this.lastAccessNanos = lastAccessNanos;
        }
    }
}
