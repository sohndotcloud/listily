package com.listily.ratelimit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-IP limits on the endpoints worth abusing: guessing passwords, spamming reset emails,
 * probing invite tokens, and using link lookup to make the server fetch pages.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    record Rule(String name, String method, String pathPrefix, int limit, Duration window) {
        boolean matches(HttpServletRequest req) {
            return method.equals(req.getMethod()) && req.getRequestURI().startsWith(pathPrefix);
        }
    }

    static final List<Rule> RULES = List.of(
            new Rule("login", "POST", "/api/auth/login", 10, Duration.ofMinutes(5)),
            new Rule("forgot", "POST", "/api/auth/forgot-password", 5, Duration.ofMinutes(15)),
            new Rule("reset", "POST", "/api/auth/reset-password", 10, Duration.ofMinutes(15)),
            new Rule("register", "POST", "/api/auth/register", 10, Duration.ofMinutes(15)),
            new Rule("invite", "GET", "/api/auth/invites/", 30, Duration.ofMinutes(15)),
            new Rule("preview", "GET", "/api/link-preview", 30, Duration.ofMinutes(1)));

    private final RateLimiter limiter;

    public RateLimitFilter() {
        this(new RateLimiter(Clock.systemUTC()));
    }

    RateLimitFilter(RateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        for (Rule rule : RULES) {
            if (!rule.matches(req)) continue;
            RateLimiter.Decision d = limiter.check(rule.name() + "|" + clientIp(req), rule.limit(), rule.window());
            if (!d.allowed()) {
                long seconds = Math.max(1, (d.retryAfter().toMillis() + 999) / 1000);
                long minutes = (seconds + 59) / 60;
                res.setStatus(429);
                res.setHeader("Retry-After", Long.toString(seconds));
                res.setContentType("application/json");
                res.getWriter().write("{\"message\":\"Too many attempts. Try again in "
                        + (seconds < 60 ? seconds + " seconds" : minutes + (minutes == 1 ? " minute" : " minutes")) + ".\"}");
                return;
            }
            break;
        }
        chain.doFilter(req, res);
    }

    /**
     * In production the app is only reachable through Caddy, which replaces X-Forwarded-For with
     * the real client address, so its last entry is trustworthy. Without a proxy, use the socket.
     */
    static String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String[] parts = xff.split(",");
            return parts[parts.length - 1].trim();
        }
        return req.getRemoteAddr();
    }
}
