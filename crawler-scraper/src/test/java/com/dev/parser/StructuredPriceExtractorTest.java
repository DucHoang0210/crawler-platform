package com.dev.parser;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class StructuredPriceExtractorTest {

    @Test
    void readsJsonLdInsideGraph() {
        var offer = StructuredPriceExtractor.extract(Jsoup.parse("""
                <script type="application/ld+json">{"@graph":[{"@type":"WebPage"},
                {"@type":["Product"],"name":"Laptop","offers":[{"price":15490000,"availability":"OutOfStock"}]}]}</script>"""));
        assertEquals(new BigDecimal("15490000"), offer.price());
        assertEquals("Laptop", offer.name());
        assertFalse(offer.inStock());
    }

    @Test
    void readsMetaTagsAndTitle() {
        var offer = StructuredPriceExtractor.extract(Jsoup.parse("""
                <meta property="og:title" content="Nồi chiên"><meta property="product:price:amount" content="1290000">"""));
        assertEquals(new BigDecimal("1290000"), offer.price());
        assertEquals("Nồi chiên", offer.name());
    }

    @Test
    void ignoresBrokenJsonLd() {
        var offer = StructuredPriceExtractor.extract(Jsoup.parse(
                "<script type=\"application/ld+json\">{broken</script><span itemprop=\"price\" content=\"99000\"></span>"));
        assertEquals(new BigDecimal("99000"), offer.price());
    }

    @Test
    void readsDecimalNumberPrice() {
        // Hoàng Hà Mobile
        var offer = StructuredPriceExtractor.extract(Jsoup.parse("""
                <script type="application/ld+json">{"@type":"Product","name":"iPhone","offers":{"price":33490000.0}}</script>"""));
        assertEquals(new BigDecimal("33490000"), offer.price());
    }
}
