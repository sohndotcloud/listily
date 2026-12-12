package com.listily.preview;

import com.listily.common.ApiErrors;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.time.Duration;
import java.util.Locale;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Fetches a product page and reads its title and price, for filling in the gift form. */
@Service
public class LinkPreviewService {
    private static final Logger log = LoggerFactory.getLogger(LinkPreviewService.class);
    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final String USER_AGENT =
            "Mozilla/5.0 (compatible; ListilyBot/1.0; gift list link preview)";

    public record LinkPreview(String url, String title, BigDecimal price, String currency, String siteName,
                              String imageUrl) {}

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER) // followed by hand so every hop is checked
            .build();

    public LinkPreview preview(String rawUrl) {
        URI uri;
        try {
            uri = SafeUrls.parse(rawUrl);
        } catch (SafeUrls.UnsafeUrlException e) {
            throw ApiErrors.badRequest(e.getMessage());
        }

        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(8))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
                        .header("Accept-Language", "en-US,en;q=0.8")
                        .GET()
                        .build();
                HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                int status = response.statusCode();

                if (status >= 300 && status < 400) {
                    response.body().close();
                    String location = response.headers().firstValue("Location").orElse(null);
                    if (location == null) break;
                    uri = uri.resolve(location);
                    SafeUrls.check(uri);
                    continue;
                }
                try (InputStream body = response.body()) {
                    if (status == 404 || status == 410) {
                        throw unreadable("That page wasn't found on the shop's website");
                    }
                    if (status == 429) {
                        throw unreadable("The shop's website is busy right now. Try again in a minute");
                    }
                    if (status >= 400) {
                        throw unreadable("The shop's website didn't let us read that page (HTTP " + status + ")");
                    }
                    String contentType = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
                    if (!contentType.isEmpty() && !contentType.contains("html")) {
                        throw unreadable("That link isn't a web page");
                    }
                    byte[] bytes = body.readNBytes(MAX_BYTES);
                    Document doc = Jsoup.parse(new java.io.ByteArrayInputStream(bytes), charsetOf(contentType), uri.toString());
                    PriceExtractor.Result r = PriceExtractor.extract(doc);
                    return new LinkPreview(uri.toString(), r.title(), r.price(), r.currency(), r.siteName(), r.imageUrl());
                }
            }
            throw unreadable("That link redirects too many times");
        } catch (SafeUrls.UnsafeUrlException e) {
            throw ApiErrors.badRequest(e.getMessage());
        } catch (java.net.http.HttpTimeoutException e) {
            throw unreadable("The shop's website took too long to respond");
        } catch (IOException e) {
            log.debug("Link preview failed for {}: {}", uri, e.toString());
            throw unreadable("Couldn't reach that website");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unreadable("Couldn't reach that website");
        }
    }

    private static String charsetOf(String contentType) {
        int i = contentType.indexOf("charset=");
        if (i < 0) return null; // let jsoup detect from <meta charset>
        String name = contentType.substring(i + 8).replaceAll("[\"';\\s].*$", "");
        try {
            return Charset.isSupported(name) ? name : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static ResponseStatusException unreadable(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
