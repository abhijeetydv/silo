package com.abhijeetydv.silobackend.security;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Extracts and validates the Bearer JWT on each request and populates SecurityContextHolder.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String CHANGE_PASSWORD_PATH = "/api/auth/change-password";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        Optional<JwtService.JwtPrincipal> principalOpt = jwtService.parseToken(token);
        if (principalOpt.isPresent() && SecurityContextHolder.getContext().getAuthentication() == null) {
            JwtService.JwtPrincipal principal = principalOpt.get();
            try {
                Optional<User> userOpt = userRepository.findByEmail(principal.email());
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    RoleEntity role = user.getRole();
                    if (user.isActive()
                            && role != null
                            && role.isActive()
                            && user.getTokenVersion() == principal.tokenVersion()
                            && role.getName().equals(principal.role())
                            && user.isMustChangePassword() == principal.restricted()) {
                        if (user.isMustChangePassword()) {
                            if (!isChangePasswordRequest(request)) {
                                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                                response.setContentType("application/json");
                                response.getWriter().write("{\"error\":\"Password change required\"}");
                                return;
                            }
                            var livePrincipal = new JwtService.JwtPrincipal(
                                    user.getEmail(), role.getName(), user.getTokenVersion(), true);
                            var auth = new UsernamePasswordAuthenticationToken(
                                    livePrincipal,
                                    null,
                                    List.of(new SimpleGrantedAuthority("ROLE_PASSWORD_CHANGE_REQUIRED")));
                            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        } else {
                            var livePrincipal = new JwtService.JwtPrincipal(
                                    user.getEmail(), role.getName(), user.getTokenVersion(), false);
                            List<GrantedAuthority> authorities = new ArrayList<>();
                            if (role.isAdmin()) {
                                authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
                            }
                            if (!"ADMIN".equals(role.getName())) {
                                authorities.add(new SimpleGrantedAuthority("ROLE_" + role.getName()));
                            }
                            var auth = new UsernamePasswordAuthenticationToken(
                                    livePrincipal,
                                    null,
                                    authorities);
                            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // Fail closed: leave SecurityContext unauthenticated on lookup failure.
            }
        }

        filterChain.doFilter(request, response);
    }

    private static boolean isChangePasswordRequest(HttpServletRequest request) {
        String contextPath = request.getContextPath() != null ? request.getContextPath() : "";
        return "POST".equalsIgnoreCase(request.getMethod())
                && (contextPath + CHANGE_PASSWORD_PATH).equals(request.getRequestURI());
    }
}
