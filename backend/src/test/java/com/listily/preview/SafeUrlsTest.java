package com.listily.preview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SafeUrlsTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost/admin", "http://127.0.0.1/", "http://10.0.0.5/", "http://192.168.1.1/",
            "http://169.254.169.254/latest/meta-data/", "http://[::1]/", "http://0.0.0.0/",
            "file:///etc/passwd", "ftp://example.com/", "http://user:pw@example.com/",
            "http://example.com:8080/", "not a url"})
    void blocksUnsafeLinks(String url) {
        assertThatThrownBy(() -> SafeUrls.parse(url)).isInstanceOf(SafeUrls.UnsafeUrlException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"100.64.0.1", "172.16.0.1", "fd00::1", "198.18.0.1", "240.0.0.1"})
    void privateRangesAreNotPublic(String ip) throws Exception {
        assertThat(SafeUrls.isPublic(InetAddress.getByName(ip))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"93.184.215.14", "8.8.8.8", "2606:4700::1111"})
    void publicAddressesAreAllowed(String ip) throws Exception {
        assertThat(SafeUrls.isPublic(InetAddress.getByName(ip))).isTrue();
    }
}
