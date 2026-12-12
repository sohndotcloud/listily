package com.listily.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final Clock clock = new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(now.get()); }
    };
    private final RateLimitFilter filter = new RateLimitFilter(new RateLimiter(clock));

    private MockHttpServletResponse send(String method, String path, String ip) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setRemoteAddr(ip);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void blocksLoginAfterTenTriesUntilWindowEnds() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = send("POST", "/api/auth/login", "1.1.1.1");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isEqualTo("300");
        assertThat(blocked.getContentAsString()).contains("Try again in 5 minutes");

        now.addAndGet(Duration.ofMinutes(5).toMillis());
        assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void countsEachAddressAndEndpointSeparately() throws Exception {
        for (int i = 0; i < 5; i++) send("POST", "/api/auth/forgot-password", "1.1.1.1");
        assertThat(send("POST", "/api/auth/forgot-password", "1.1.1.1").getStatus()).isEqualTo(429);
        assertThat(send("POST", "/api/auth/forgot-password", "2.2.2.2").getStatus()).isEqualTo(200);
        assertThat(send("POST", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
    }

    @Test
    void leavesOtherRequestsAlone() throws Exception {
        for (int i = 0; i < 100; i++) {
            assertThat(send("GET", "/api/lists", "1.1.1.1").getStatus()).isEqualTo(200);
            assertThat(send("GET", "/api/auth/login", "1.1.1.1").getStatus()).isEqualTo(200);
        }
    }

    @Test
    void usesLastForwardedAddress() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setRemoteAddr("172.18.0.4");
        req.addHeader("X-Forwarded-For", "6.6.6.6, 203.0.113.9");
        assertThat(RateLimitFilter.clientIp(req)).isEqualTo("203.0.113.9");
        assertThat(RateLimitFilter.clientIp(new MockHttpServletRequest())).isEqualTo("127.0.0.1");
    }
}
