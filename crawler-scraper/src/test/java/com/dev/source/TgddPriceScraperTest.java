package com.dev.source;

import com.dev.dto.PriceResultResponse;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** HTML rút gọn theo các class giá thường thấy trên TGDĐ/ĐMX. */
class TgddPriceScraperTest {

    private PriceResultResponse parse(String html) {
        return TgddPriceScraper.parse(Jsoup.parse(html, "https://www.thegioididong.com/dtdd/x"), html);
    }

    @Test
    void parsesPresentAndOldPrice() {
        PriceResultResponse r = parse("""
                <h1>Điện thoại iPhone 15 128GB</h1>
                <div class="box-price">
                  <p class="box-price-present">17.990.000₫ *</p>
                  <p class="box-price-old">22.990.000₫</p>
                  <p class="box-price-percent">-21%</p>
                </div>""");
        assertEquals(new BigDecimal("17990000"), r.effectivePrice());
        assertEquals(new BigDecimal("22990000"), r.regularPrice());
        assertEquals(new BigDecimal("17990000"), r.salePrice());
        assertEquals("Điện thoại iPhone 15 128GB", r.productName());
        assertTrue(r.inStock());
    }

    @Test
    void parsesAlternativeLayout() {
        PriceResultResponse r = parse("""
                <h1>Máy lạnh</h1><div class="bs_price"><strong>8.490.000₫</strong><em>9.990.000₫</em></div>""");
        assertEquals(new BigDecimal("8490000"), r.effectivePrice());
        assertEquals(new BigDecimal("9990000"), r.regularPrice());
    }

    @Test
    void fallsBackToJsonLd() {
        PriceResultResponse r = parse("""
                <script type="application/ld+json">{"@type":"Product","name":"Tai nghe",
                "offers":{"@type":"Offer","price":"590000","availability":"https://schema.org/InStock"}}</script>""");
        assertEquals(new BigDecimal("590000"), r.effectivePrice());
    }

    @Test
    void detectsOutOfStock() {
        PriceResultResponse r = parse("""
                <h1>X</h1><p class="box-price-present">1.000.000₫</p><div class="productstatus">Tạm hết hàng</div>""");
        assertFalse(r.inStock());
    }

    @Test
    void failsWithoutPrice() {
        assertThrows(IllegalStateException.class, () -> parse("<h1>Ngừng kinh doanh</h1>"));
    }
}
