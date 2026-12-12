package com.listily.preview;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Reads a product's name and price from the structured data most shops publish for search engines
 * and link previews: schema.org JSON-LD, Open Graph / product meta tags, then microdata.
 * Pages that only render prices with JavaScript won't have a price here.
 */
final class PriceExtractor {
    private static final ObjectMapper JSON = new ObjectMapper();

    record Result(String title, BigDecimal price, String currency, String siteName, String imageUrl) {}

    private record Price(BigDecimal amount, String currency) {}

    private PriceExtractor() {}

    static Result extract(Document doc) {
        String jsonLdName = null;
        String jsonLdImage = null;
        Price price = null;

        for (Element script : doc.select("script[type=application/ld+json]")) {
            JsonNode product = findProduct(script.data());
            if (product == null) continue;
            if (jsonLdName == null) jsonLdName = text(product.get("name"));
            if (jsonLdImage == null) jsonLdImage = imageOf(product.get("image"));
            if (price == null) price = offerPrice(product.get("offers"));
            if (price != null) break;
        }

        if (price == null) {
            BigDecimal amount = parsePrice(meta(doc, "product:price:amount", "og:price:amount"));
            if (amount != null) {
                price = new Price(amount, meta(doc, "product:price:currency", "og:price:currency"));
            }
        }

        if (price == null) {
            Element el = doc.selectFirst("[itemprop=price]");
            if (el != null) {
                BigDecimal amount = parsePrice(el.hasAttr("content") ? el.attr("content") : el.text());
                if (amount != null) {
                    Element cur = doc.selectFirst("[itemprop=priceCurrency]");
                    price = new Price(amount, cur == null ? null
                            : (cur.hasAttr("content") ? cur.attr("content") : cur.text()));
                }
            }
        }

        // The structured-data product name is usually the cleanest; page titles tend to carry the shop's name.
        String siteName = meta(doc, "og:site_name");
        // But when the share title is that name plus detail (e.g. the color), the share title is better.
        String host = hostOf(doc.location());
        String productName = cleanTitle(jsonLdName, siteName, host);
        String shareTitle = cleanTitle(meta(doc, "og:title", "twitter:title"), siteName, host);
        String title = productName != null && shareTitle != null
                && shareTitle.length() > productName.length()
                && shareTitle.toLowerCase(Locale.ROOT).contains(productName.toLowerCase(Locale.ROOT))
                ? shareTitle
                : firstNonBlank(productName, shareTitle, cleanTitle(doc.title(), siteName, host));
        return new Result(clean(title, 200),
                price == null ? null : price.amount(),
                price == null || price.currency() == null ? null : price.currency().trim().toUpperCase(Locale.ROOT),
                clean(siteName, 100),
                httpUrl(doc, firstNonBlank(metaUrl(doc, "og:image:secure_url", "og:image", "twitter:image"), jsonLdImage)));
    }

    /** schema.org image can be a URL string, a list of them, or an ImageObject. */
    private static String imageOf(JsonNode image) {
        if (image == null) return null;
        if (image.isArray()) return image.isEmpty() ? null : imageOf(image.get(0));
        if (image.isObject()) return text(image.get("url"));
        return text(image);
    }

    private static String metaUrl(Document doc, String... names) {
        for (String name : names) {
            Element el = doc.selectFirst("meta[property=" + name + "], meta[name=" + name + "]");
            if (el != null && !el.attr("content").isBlank()) return el.attr("content").trim();
        }
        return null;
    }

    /** Resolves relative image URLs against the page and only keeps plain http(s) ones. */
    private static String httpUrl(Document doc, String url) {
        if (url == null || url.isBlank()) return null;
        String resolved = url.startsWith("//") ? "https:" + url : url;
        try {
            URI base = doc.location() == null || doc.location().isBlank() ? null : URI.create(doc.location());
            URI u = base == null ? URI.create(resolved) : base.resolve(resolved);
            String scheme = u.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) return null;
            String out = u.toString();
            return out.length() > 2000 ? null : out;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Finds the first schema.org Product anywhere in a JSON-LD block (arrays, @graph, nested). */
    private static JsonNode findProduct(String json) {
        JsonNode root;
        try {
            root = JSON.readTree(json);
        } catch (Exception e) {
            return null;
        }
        Deque<JsonNode> queue = new ArrayDeque<>();
        if (root != null) queue.add(root);
        int visited = 0;
        while (!queue.isEmpty() && visited++ < 500) {
            JsonNode node = queue.poll();
            if (node.isObject() && isType(node.get("@type"), "Product", "ProductGroup")) {
                return node;
            }
            if (node.isContainerNode()) {
                node.forEach(queue::add);
            }
        }
        return null;
    }

    private static boolean isType(JsonNode type, String... wanted) {
        if (type == null) return false;
        if (type.isArray()) {
            for (JsonNode t : type) if (isType(t, wanted)) return true;
            return false;
        }
        String value = type.asText();
        for (String w : wanted) {
            if (value.equalsIgnoreCase(w) || value.endsWith("/" + w)) return true;
        }
        return false;
    }

    private static Price offerPrice(JsonNode offers) {
        if (offers == null) return null;
        if (offers.isArray()) {
            for (JsonNode offer : offers) {
                Price p = offerPrice(offer);
                if (p != null) return p;
            }
            return null;
        }
        String currency = text(offers.get("priceCurrency"));
        for (String field : new String[] {"price", "lowPrice"}) {
            BigDecimal amount = parsePrice(text(offers.get(field)));
            if (amount != null) return new Price(amount, currency);
        }
        JsonNode spec = offers.get("priceSpecification");
        if (spec != null) {
            Price p = offerPrice(spec);
            if (p != null) return new Price(p.amount(), p.currency() != null ? p.currency() : currency);
        }
        // Some shops nest offers (AggregateOffer → offers[]).
        return offerPrice(offers.get("offers"));
    }

    /**
     * Parses "24.50", "$1,299.99", "1.299,99 €", "1 299,00" and similar. Returns null if there's no usable number.
     */
    static BigDecimal parsePrice(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("[^0-9.,]", "");
        if (s.isEmpty() || !s.matches(".*\\d.*")) return null;

        int lastDot = s.lastIndexOf('.');
        int lastComma = s.lastIndexOf(',');
        if (lastDot >= 0 && lastComma >= 0) {
            // Whichever separator comes last is the decimal point.
            if (lastComma > lastDot) {
                s = s.replace(".", "").replace(',', '.');
            } else {
                s = s.replace(",", "");
            }
        } else if (lastComma >= 0) {
            // A lone comma followed by 1-2 digits is a decimal comma; otherwise it's a thousands separator.
            int decimals = s.length() - lastComma - 1;
            s = (decimals == 1 || decimals == 2) && s.indexOf(',') == lastComma
                    ? s.replace(',', '.')
                    : s.replace(",", "");
        } else if (lastDot >= 0 && s.indexOf('.') != lastDot) {
            s = s.replace(".", ""); // "1.299.000" style thousands
        }
        try {
            BigDecimal value = new BigDecimal(s).setScale(2, RoundingMode.HALF_UP);
            if (value.signum() <= 0 || value.compareTo(new BigDecimal("99999999")) > 0) return null;
            return value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final Pattern PREFIX = Pattern.compile("^(.{2,40}?)\\s*[:|]\\s+(.+)$");
    private static final Pattern SUFFIX = Pattern.compile("^(.+?)\\s+[|\\-\u2013\u2014:\u2022\u00b7]\\s+([^|\\-\u2013\u2014:\u2022\u00b7]{2,60})$");

    /**
     * Strips the shop's name from a page title: "Amazon.com: Wool Beanie" and "Wool Beanie | Target"
     * both become "Wool Beanie". Only removes a part that matches the site name or the domain.
     */
    static String cleanTitle(String title, String siteName, String host) {
        if (title == null) return null;
        List<String> brands = new ArrayList<>();
        if (siteName != null && normalize(siteName).length() >= 3) brands.add(normalize(siteName));
        String hostBrand = hostBrand(host);
        if (hostBrand != null && hostBrand.length() >= 3) brands.add(hostBrand);
        if (brands.isEmpty()) return title.trim();

        String t = title.trim();
        Matcher prefix = PREFIX.matcher(t);
        if (prefix.matches() && isBrand(prefix.group(1), brands)) {
            t = prefix.group(2).trim();
        }
        for (int i = 0; i < 2; i++) {
            Matcher suffix = SUFFIX.matcher(t);
            if (suffix.matches() && isBrand(suffix.group(2), brands)) {
                t = suffix.group(1).trim();
            } else {
                break;
            }
        }
        return t.isEmpty() ? title.trim() : t;
    }

    private static boolean isBrand(String part, List<String> brands) {
        String n = normalize(part);
        if (n.length() < 3) return false;
        for (String b : brands) {
            if (n.equals(b) || n.contains(b) || (n.length() >= 4 && b.contains(n))) return true;
        }
        return false;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** "www.target.com" → "target", "shop.example.co.uk" → "example". */
    private static String hostBrand(String host) {
        if (host == null) return null;
        String[] labels = host.toLowerCase(Locale.ROOT).split("\\.");
        if (labels.length < 2) return null;
        int i = labels.length - 2;
        if (labels.length >= 3 && labels[i].length() <= 3 && labels[labels.length - 1].length() == 2) i--; // co.uk, com.au
        return normalize(labels[i]);
    }

    private static String hostOf(String url) {
        try {
            return url == null || url.isBlank() ? null : URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String meta(Document doc, String... names) {
        for (String name : names) {
            Element el = doc.selectFirst("meta[property=" + name + "], meta[name=" + name + "], meta[itemprop=" + name + "]");
            if (el != null && !el.attr("content").isBlank()) return el.attr("content").trim();
        }
        return null;
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull() || node.isContainerNode()) return null;
        String s = node.asText();
        return s.isBlank() ? null : s;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }

    private static String clean(String s, int max) {
        if (s == null) return null;
        String t = s.replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max).trim() : t;
    }
}
