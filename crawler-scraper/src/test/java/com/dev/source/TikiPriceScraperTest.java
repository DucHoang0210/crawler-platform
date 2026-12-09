package com.dev.source;

import com.dev.dto.PriceResultResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** Fixture rút gọn theo các field của Tiki API v2 (price, list_price, inventory_status...). */
class TikiPriceScraperTest {

    @Test
    void buildsApiUrlFromProductUrl() {
        assertEquals("https://tiki.vn/api/v2/products/271966786",
                TikiPriceScraper.apiUrl("https://tiki.vn/apple-iphone-15-p271966786.html"));
        assertEquals("https://tiki.vn/api/v2/products/271966786?spid=271966787",
                TikiPriceScraper.apiUrl("https://tiki.vn/apple-iphone-15-p271966786.html?spid=271966787&src=x"));
        assertThrows(IllegalArgumentException.class, () -> TikiPriceScraper.apiUrl("https://tiki.vn/khuyen-mai"));
    }

    @Test
    void parsesSalePriceAndStock() throws Exception {
        String body = """
                {"id":271966786,"name":"Apple iPhone 15","price":17990000,"list_price":22990000,
                 "original_price":22990000,"discount_rate":22,"inventory_status":"available"}""";
        PriceResultResponse r = TikiPriceScraper.parse(new ObjectMapper().readTree(body), body);
        assertEquals(new BigDecimal("17990000"), r.effectivePrice());
        assertEquals(new BigDecimal("22990000"), r.regularPrice());
        assertEquals(new BigDecimal("17990000"), r.salePrice());
        assertTrue(r.inStock());
        assertEquals("Apple iPhone 15", r.productName());
        assertEquals("Giảm 22%", r.promotionText());
    }

    @Test
    void parsesOutOfStockWithoutDiscount() throws Exception {
        String body = """
                {"id":1,"name":"X","price":500000,"list_price":500000,"inventory_status":"out_of_stock"}""";
        PriceResultResponse r = TikiPriceScraper.parse(new ObjectMapper().readTree(body), body);
        assertEquals(new BigDecimal("500000"), r.regularPrice());
        assertNull(r.salePrice());
        assertFalse(r.inStock());
    }

    @Test
    void failsWhenNoPrice() throws Exception {
        String body = "{\"id\":1,\"name\":\"X\"}";
        assertThrows(IllegalStateException.class,
                () -> TikiPriceScraper.parse(new ObjectMapper().readTree(body), body));
    }
}
