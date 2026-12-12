package com.listily.preview;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * Guards server-side fetching of user-supplied links (SSRF protection): only http/https on the
 * default ports, and only hosts that resolve to public internet addresses.
 */
final class SafeUrls {
    private SafeUrls() {}

    static class UnsafeUrlException extends Exception {
        UnsafeUrlException(String message) {
            super(message);
        }
    }

    static URI parse(String raw) throws UnsafeUrlException {
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException e) {
            throw new UnsafeUrlException("That doesn't look like a valid link");
        }
        check(uri);
        return uri;
    }

    static void check(URI uri) throws UnsafeUrlException {
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new UnsafeUrlException("Only http and https links are supported");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new UnsafeUrlException("That doesn't look like a valid link");
        }
        if (uri.getUserInfo() != null) {
            throw new UnsafeUrlException("Links with usernames or passwords aren't supported");
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443) {
            throw new UnsafeUrlException("Only links on standard ports are supported");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(uri.getHost());
        } catch (UnknownHostException e) {
            throw new UnsafeUrlException("Couldn't find that website");
        }
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw new UnsafeUrlException("That link points to a private network address");
            }
        }
    }

    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet6Address) {
            return (b[0] & 0xfe) != 0xfc; // fc00::/7 unique local
        }
        int first = b[0] & 0xff;
        int second = b[1] & 0xff;
        if (first == 0) return false;                                   // 0.0.0.0/8
        if (first == 100 && second >= 64 && second <= 127) return false; // 100.64.0.0/10 carrier-grade NAT
        if (first == 192 && second == 0 && (b[2] & 0xff) == 0) return false; // 192.0.0.0/24
        if (first == 198 && (second == 18 || second == 19)) return false;    // 198.18.0.0/15 benchmarking
        return first < 240;                                             // 240.0.0.0/4 reserved
    }
}
