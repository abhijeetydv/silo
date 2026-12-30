package com.abhijeetydv.silobackend.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class RateLimitFilterTest {

    private AtomicLong clockNanos;
    private RateLimitFilter filter;

    @BeforeEach
    void setUp() {
        clockNanos = new AtomicLong(1_000_000_000L);
        filter = new RateLimitFilter(true, 2, 1, 2, 1, 1, 1, "", 100, 15, clockNanos::get);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void spoofedXForwardedForIsIgnoredWhenNoTrustedProxyConfigured() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("198.51.100.50");
            request.addHeader("X-Forwarded-For", "203.0.113." + (10 + i));
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        // Third request with yet another spoofed X-Forwarded-For still hits the same remoteAddr bucket
        MockHttpServletRequest blockedRequest = new MockHttpServletRequest("POST", "/api/auth/login");
        blockedRequest.setRemoteAddr("198.51.100.50");
        blockedRequest.addHeader("X-Forwarded-For", "203.0.113.99");
        MockHttpServletResponse blockedResponse = new MockHttpServletResponse();

        filter.doFilter(blockedRequest, blockedResponse, chain);

        assertThat(blockedResponse.getStatus()).isEqualTo(429);
        assertThat(blockedResponse.getContentType()).startsWith("application/json");
        assertThat(Long.parseLong(blockedResponse.getHeader("Retry-After"))).isGreaterThanOrEqualTo(1L);
        assertThat(blockedResponse.getContentAsString())
                .isEqualTo("{\"message\": \"Too many requests. Please try again later.\"}");
        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    void untrustedDirectPeerCannotSpoofXForwardedForEvenWhenTrustedProxiesConfigured() throws Exception {
        RateLimitFilter proxyAwareFilter = new RateLimitFilter(
                true, 2, 1, 2, 1, 1, 1, "10.0.0.1,10.0.0.2", 100, 15, clockNanos::get);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("198.51.100.77");
            request.addHeader("X-Forwarded-For", "192.0.2." + (1 + i));
            MockHttpServletResponse response = new MockHttpServletResponse();
            proxyAwareFilter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blocked = new MockHttpServletRequest("POST", "/api/auth/login");
        blocked.setRemoteAddr("198.51.100.77");
        blocked.addHeader("X-Forwarded-For", "192.0.2.250");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        proxyAwareFilter.doFilter(blocked, blockedRes, chain);

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    void trustedProxyStripsRightmostTrustedHopsAndUsesRightmostUntrustedClientIp() throws Exception {
        RateLimitFilter proxyAwareFilter = new RateLimitFilter(
                true, 2, 1, 2, 1, 1, 1, "10.0.0.1, 10.0.0.2", 100, 15, clockNanos::get);
        FilterChain chain = mock(FilterChain.class);

        // Client spoofs leftmost 1.1.1.1 / 2.2.2.2, but trusted proxy chain appends real client 203.0.113.10
        String[] spoofedPrefixes = {"1.1.1.1", "2.2.2.2"};
        for (String spoofed : spoofedPrefixes) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("10.0.0.2");
            request.addHeader("X-Forwarded-For", spoofed + ", 203.0.113.10, 10.0.0.1");
            MockHttpServletResponse response = new MockHttpServletResponse();
            proxyAwareFilter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blocked = new MockHttpServletRequest("POST", "/api/auth/login");
        blocked.setRemoteAddr("10.0.0.2");
        blocked.addHeader("X-Forwarded-For", "9.9.9.9, 203.0.113.10, 10.0.0.1");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        proxyAwareFilter.doFilter(blocked, blockedRes, chain);

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(Long.parseLong(blockedRes.getHeader("Retry-After"))).isGreaterThanOrEqualTo(1L);
        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    void trustedProxyFallsBackToRemoteAddrWhenForwardedHeaderMissingOrAllTrusted() {
        RateLimitFilter proxyAwareFilter = new RateLimitFilter(
                true, 2, 1, 2, 1, 1, 1, "10.0.0.1,10.0.0.2", 100, 15, clockNanos::get);

        MockHttpServletRequest missingHeader = new MockHttpServletRequest("POST", "/api/auth/login");
        missingHeader.setRemoteAddr("10.0.0.1");
        assertThat(proxyAwareFilter.resolveClientIp(missingHeader)).isEqualTo("10.0.0.1");

        MockHttpServletRequest onlyTrusted = new MockHttpServletRequest("POST", "/api/auth/login");
        onlyTrusted.setRemoteAddr("10.0.0.2");
        onlyTrusted.addHeader("X-Forwarded-For", "10.0.0.1, 10.0.0.2");
        assertThat(proxyAwareFilter.resolveClientIp(onlyTrusted)).isEqualTo("10.0.0.2");
    }

    @Test
    void bucketRetentionBoundsMapSizeAndEvictsStaleEntriesWithoutResettingActiveCaller() throws Exception {
        RateLimitFilter boundedFilter = new RateLimitFilter(
                true, 2, 1, 2, 1, 1, 1, "", 3, 15, clockNanos::get);
        FilterChain chain = mock(FilterChain.class);

        // Two stale IPs created at t=1s
        for (int i = 1; i <= 2; i++) {
            MockHttpServletRequest staleReq = new MockHttpServletRequest("POST", "/api/auth/login");
            staleReq.setRemoteAddr("192.0.2." + i);
            boundedFilter.doFilter(staleReq, new MockHttpServletResponse(), chain);
        }
        assertThat(boundedFilter.currentBucketCount()).isEqualTo(2);

        // Advance clock 16 minutes so stale entries expire, then active caller exhausts its 2-request limit
        clockNanos.addAndGet(TimeUnit.MINUTES.toNanos(16));
        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest activeReq = new MockHttpServletRequest("POST", "/api/auth/login");
            activeReq.setRemoteAddr("198.51.100.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            boundedFilter.doFilter(activeReq, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        // New IP triggers cleanup of stale entries while keeping active caller's exhausted bucket intact
        MockHttpServletRequest burstReq = new MockHttpServletRequest("POST", "/api/auth/login");
        burstReq.setRemoteAddr("198.51.100.2");
        boundedFilter.doFilter(burstReq, new MockHttpServletResponse(), chain);

        assertThat(boundedFilter.currentBucketCount()).isLessThanOrEqualTo(3);

        // Active caller must still be rate limited (not reset by cleanup)
        MockHttpServletRequest activeBlocked = new MockHttpServletRequest("POST", "/api/auth/login");
        activeBlocked.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse activeBlockedRes = new MockHttpServletResponse();
        boundedFilter.doFilter(activeBlocked, activeBlockedRes, chain);
        assertThat(activeBlockedRes.getStatus()).isEqualTo(429);

        // Further burst beyond maxBuckets keeps map size bounded
        for (int i = 10; i < 20; i++) {
            MockHttpServletRequest floodReq = new MockHttpServletRequest("POST", "/api/auth/login");
            floodReq.setRemoteAddr("203.0.113." + i);
            boundedFilter.doFilter(floodReq, new MockHttpServletResponse(), chain);
        }
        assertThat(boundedFilter.currentBucketCount()).isLessThanOrEqualTo(3);
    }

    @Test
    void chatAndStreamSharePerUserBucket() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        authenticate("alice@example.com");

        MockHttpServletRequest chatRequest = new MockHttpServletRequest("POST", "/api/chat");
        MockHttpServletResponse chatResponse = new MockHttpServletResponse();
        filter.doFilter(chatRequest, chatResponse, chain);
        assertThat(chatResponse.getStatus()).isEqualTo(200);

        MockHttpServletRequest streamRequest = new MockHttpServletRequest("POST", "/api/chat/stream");
        MockHttpServletResponse streamResponse = new MockHttpServletResponse();
        filter.doFilter(streamRequest, streamResponse, chain);
        assertThat(streamResponse.getStatus()).isEqualTo(200);

        MockHttpServletRequest blockedStreamRequest = new MockHttpServletRequest("POST", "/api/chat/stream");
        MockHttpServletResponse blockedStreamResponse = new MockHttpServletResponse();
        filter.doFilter(blockedStreamRequest, blockedStreamResponse, chain);
        assertThat(blockedStreamResponse.getStatus()).isEqualTo(429);
        assertThat(blockedStreamResponse.getHeader("Retry-After")).isNotBlank();
        verify(chain, times(2)).doFilter(any(), any());

        authenticate("bob@example.com");
        MockHttpServletRequest bobRequest = new MockHttpServletRequest("POST", "/api/chat");
        MockHttpServletResponse bobResponse = new MockHttpServletResponse();
        filter.doFilter(bobRequest, bobResponse, chain);
        assertThat(bobResponse.getStatus()).isEqualTo(200);
        verify(chain, times(3)).doFilter(any(), any());
    }

    @Test
    void unauthenticatedAndAnonymousChatOrUploadRequestsBypassFilter() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest unauthChat = new MockHttpServletRequest("POST", "/api/chat");
        filter.doFilter(unauthChat, new MockHttpServletResponse(), chain);

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        MockHttpServletRequest anonUpload = new MockHttpServletRequest("POST", "/api/docs/upload");
        filter.doFilter(anonUpload, new MockHttpServletResponse(), chain);

        verify(chain, times(2)).doFilter(any(), any());
    }

    @Test
    void uploadRateLimitsAuthenticatedUser() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        authenticate("admin@example.com");

        MockHttpServletRequest first = new MockHttpServletRequest("POST", "/api/docs/upload");
        MockHttpServletResponse firstRes = new MockHttpServletResponse();
        filter.doFilter(first, firstRes, chain);
        assertThat(firstRes.getStatus()).isEqualTo(200);

        MockHttpServletRequest second = new MockHttpServletRequest("POST", "/api/docs/upload");
        MockHttpServletResponse secondRes = new MockHttpServletResponse();
        filter.doFilter(second, secondRes, chain);
        assertThat(secondRes.getStatus()).isEqualTo(429);
        verify(chain, times(1)).doFilter(any(), any());
    }

    @Test
    void disabledFilterPassesAllRequestsThrough() throws Exception {
        RateLimitFilter disabledFilter = new RateLimitFilter(false, 1, 1, 1, 1, 1, 1, "", 100, 15, clockNanos::get);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 3; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr("192.0.2.1");
            MockHttpServletResponse response = new MockHttpServletResponse();
            disabledFilter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        verify(chain, times(3)).doFilter(any(), any());
    }

    @Test
    void getRequestsAreNotRateLimited() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        authenticate("alice@example.com");

        MockHttpServletRequest getRequest = new MockHttpServletRequest("GET", "/api/chat");
        MockHttpServletResponse getResponse = new MockHttpServletResponse();
        filter.doFilter(getRequest, getResponse, chain);

        assertThat(getResponse.getStatus()).isEqualTo(200);
        verify(chain, times(1)).doFilter(any(), any());
    }

    private static void authenticate(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }
}
