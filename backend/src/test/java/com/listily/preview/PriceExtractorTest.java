package com.listily.preview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceExtractorTest {

    private static PriceExtractor.Result extract(String html) {
        return PriceExtractor.extract(Jsoup.parse(html, "https://shop.example"));
    }

    @Test
    void readsJsonLdProductInGraph() {
        var r = extract("""
                <html><head><title>Beanie | Shop</title>
                <script type="application/ld+json">
                {"@context":"https://schema.org","@graph":[
                  {"@type":"BreadcrumbList"},
                  {"@type":"Product","name":"Wool Beanie",
                   "offers":[{"@type":"Offer","price":"24.50","priceCurrency":"usd"}]}]}
                </script></head></html>""");
        assertThat(r.price()).isEqualByComparingTo("24.50");
        assertThat(r.currency()).isEqualTo("USD");
        assertThat(r.title()).isEqualTo("Wool Beanie"); // product name beats the page <title>
    }

    @Test
    void readsAggregateOfferLowPriceAndPriceSpecification() {
        var agg = extract("""
                <script type="application/ld+json">
                [{"@type":["Product"],"name":"Lamp","offers":{"@type":"AggregateOffer","lowPrice":79,"priceCurrency":"EUR"}}]
                </script>""");
        assertThat(agg.price()).isEqualByComparingTo("79.00");
        assertThat(agg.currency()).isEqualTo("EUR");
        assertThat(agg.title()).isEqualTo("Lamp");

        var spec = extract("""
                <script type="application/ld+json">
                {"@type":"Product","offers":{"priceSpecification":{"price":"15.99","priceCurrency":"GBP"}}}
                </script>""");
        assertThat(spec.price()).isEqualByComparingTo("15.99");
        assertThat(spec.currency()).isEqualTo("GBP");
    }

    @Test
    void fallsBackToMetaTagsThenMicrodata() {
        var meta = extract("""
                <meta property="og:title" content="Coffee set">
                <meta property="og:site_name" content="Brew Co">
                <meta property="og:price:amount" content="58.00">
                <meta property="og:price:currency" content="USD">""");
        assertThat(meta.price()).isEqualByComparingTo("58");
        assertThat(meta.title()).isEqualTo("Coffee set");
        assertThat(meta.siteName()).isEqualTo("Brew Co");

        var micro = extract("""
                <div itemscope itemtype="https://schema.org/Product">
                  <span itemprop="price" content="1299.99">$1,299.99</span>
                  <meta itemprop="priceCurrency" content="USD">
                </div>""");
        assertThat(micro.price()).isEqualByComparingTo("1299.99");
        assertThat(micro.currency()).isEqualTo("USD");
    }

    @Test
    void ignoresBrokenJsonAndPagesWithoutPrices() {
        var r = extract("""
                <title>Just a blog post</title>
                <script type="application/ld+json">{not json</script>""");
        assertThat(r.price()).isNull();
        assertThat(r.title()).isEqualTo("Just a blog post");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "24.50|24.50", "$1,299.99|1299.99", "1.299,99 €|1299.99", "1 299,00|1299.00",
            "12,5|12.50", "1,299|1299.00", "USD 35|35.00", "1.299.000|1299000.00"})
    void parsesPriceFormats(String input, String expected) {
        assertThat(PriceExtractor.parsePrice(input)).isEqualByComparingTo(new BigDecimal(expected));
    }

    @ParameterizedTest
    @CsvSource({"''", "free", "0", "0.00"})
    void rejectsNonPrices(String input) {
        assertThat(PriceExtractor.parsePrice(input)).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Amazon.com: Wool Beanie, Forest Green;'';www.amazon.com;Wool Beanie, Forest Green",
            "Bounty Paper Towels - 6 Mega Rolls : Target;'';www.target.com;Bounty Paper Towels - 6 Mega Rolls",
            "Pour-Over Set | Brew Co;Brew Co;brewco.example;Pour-Over Set",
            "Lamp – IKEA;IKEA;www.ikea.co.uk;Lamp",
            "Women's Tree Glider - Seagrass (Parchment Sole);Allbirds;www.allbirds.com;Women's Tree Glider - Seagrass (Parchment Sole)",
            "Trail Shoe - Blue - Allbirds;Allbirds;www.allbirds.com;Trail Shoe - Blue",
            "Kids: Rain Boots;'';shop.example;Kids: Rain Boots"})
    void stripsShopNameFromTitles(String title, String siteName, String host, String expected) {
        assertThat(PriceExtractor.cleanTitle(title, siteName.isEmpty() ? null : siteName, host)).isEqualTo(expected);
    }

    @Test
    void prefersMoreSpecificShareTitleOverProductName() {
        var r = PriceExtractor.extract(Jsoup.parse("""
                <meta property="og:title" content="Tree Glider - Seagrass | Allbirds">
                <meta property="og:site_name" content="Allbirds">
                <script type="application/ld+json">{"@type":"Product","name":"Tree Glider","offers":{"price":"140"}}</script>
                """, "https://www.allbirds.com/products/x"));
        assertThat(r.title()).isEqualTo("Tree Glider - Seagrass");
    }

    @Test
    void readsProductImage() {
        var og = PriceExtractor.extract(Jsoup.parse(
                "<meta property=\"og:image\" content=\"/img/beanie.jpg\">", "https://shop.example/p/1"));
        assertThat(og.imageUrl()).isEqualTo("https://shop.example/img/beanie.jpg");

        var ld = PriceExtractor.extract(Jsoup.parse("""
                <script type="application/ld+json">
                {"@type":"Product","name":"Lamp","image":[{"@type":"ImageObject","url":"//cdn.example/lamp.png"}]}
                </script>""", "https://shop.example/p/2"));
        assertThat(ld.imageUrl()).isEqualTo("https://cdn.example/lamp.png");

        var bad = PriceExtractor.extract(Jsoup.parse(
                "<meta property=\"og:image\" content=\"javascript:alert(1)\">", "https://shop.example/"));
        assertThat(bad.imageUrl()).isNull();
    }

    @Test
    void cleansTitleUsingPageHost() {
        var r = PriceExtractor.extract(Jsoup.parse("<title>Amazon.com: Kindle Paperwhite</title>", "https://www.amazon.com/dp/X"));
        assertThat(r.title()).isEqualTo("Kindle Paperwhite");
    }
}
