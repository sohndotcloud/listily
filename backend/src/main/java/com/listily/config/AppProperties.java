package com.listily.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(
        String baseUrl,
        String mailFrom,
        String jwtSecret,
        int jwtTtlHours,
        String adminEmail) {

    /** Base URL without a trailing slash, for building links in emails. */
    public String link(String path) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base + path;
    }
}
