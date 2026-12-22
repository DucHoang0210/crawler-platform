package com.dev.shopping;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Dữ liệu mẫu rút gọn từ phản hồi thật ngày 22/12/2026. */
class ShoppingSourcesTest {

    private static final String TIKI = "https://tiki.vn/api/v2/products";

    private final ObjectMapper mapper = new ObjectMapper();

    private static ShoppingHttpClient fakeHttp(Map<String, String> responses) {
        return new ShoppingHttpClient("test") {
            @Override
            public String get(String url) {
                return responses.entrySet().stream().filter(e -> url.startsWith(e.getKey())).findFirst()
                        .orElseThrow(() -> new AssertionError("Không mong đợi gọi " + url)).getValue();
            }
        };
    }

    @Test
    void tikiKeepsCheapestColourOfEachVersion() {
        String list = """
                {"data":[{"id":278628866,"name":"Apple iPhone 17 Pro Max","url_path":"apple-iphone-17-pro-max-p278628866.html?spid=1",
                "price":33500000,"rating_average":5,"review_count":79,"quantity_sold":{"value":6449},"seller_name":"Tiki Trading"},
                {"id":1,"name":"Ốp Lưng Dành Cho iPhone 17 Pro Max","url_path":"op-p1.html","price":59000}]}""";
        String detail = """
                {"price":33500000,"inventory_status":"available","current_seller":{"name":"Tiki Trading"},"configurable_products":[
                {"id":278630786,"name":"Apple iPhone 17 Pro Max  - Bạc - 256GB","option1":"Bạc","price":33990000,"inventory_status":"available","seller":{"name":"Tiki Trading"}},
                {"id":278630782,"name":"Apple iPhone 17 Pro Max  - Xanh đậm - 256GB","option1":"Xanh đậm","price":33500000,"inventory_status":"available","seller":{"name":"Tiki Trading"}},
                {"id":3,"name":"Apple iPhone 17 Pro Max  - Bạc - 512GB","option1":"Bạc","price":39990000,"inventory_status":"available"}]}""";
        SourceResult result = new TikiShoppingSource(
                fakeHttp(Map.of(TIKI + "?", list, TIKI + "/278628866", detail)), mapper)
                .search(ProductSpec.parse("iphone 17 pro max 256gb"), ItemCondition.NEW);

        assertEquals(1, result.offers().size());
        Offer offer = result.offers().get(0);
        assertEquals(new BigDecimal("33500000"), offer.price());
        assertEquals("Xanh đậm", offer.option());
        assertEquals(256, offer.storageGb());
        assertEquals(6449, offer.soldCount());
        assertNull(offer.stockQuantity());
        assertTrue(offer.versionConfirmed());
        assertTrue(offer.trustedSeller());
        assertEquals("https://tiki.vn/apple-iphone-17-pro-max-p278628866.html?spid=278630782", offer.url());
    }

    private static String cellphonesPage(String category, String name, String price, String stock) {
        return """
                <html><script type="application/ld+json">{"@type":"BreadcrumbList","itemListElement":[
                {"item":{"@id":"https://cellphones.com.vn/"}},{"item":{"@id":"https://cellphones.com.vn/%s.html"}}]}</script>
                <script type="application/ld+json">{"@type":"Product","name":"%s","image":"https://cdn2.cellphones.com.vn/a.png",
                "offers":{"price":"%s","itemCondition":"https://schema.org/NewCondition","availability":"https://schema.org/%s"},
                "additionalProperty":[{"name":"Dung lượng RAM","value":"6 GB"},{"name":"Bộ nhớ trong","value":"128 GB"}],
                "aggregateRating":{"ratingValue":"5","reviewCount":"19"}}</script></html>"""
                .formatted(category, name, price, stock);
    }

    private CellphonesShoppingSource cellphones(List<String> slugs, Map<String, String> pages) {
        ShoppingCacheStore store = new ShoppingCacheStore() {
            @Override
            public Optional<Entry> get(String key) {
                return Optional.of(new Entry(String.join("\n", slugs), java.time.Instant.now()));
            }

            @Override
            public void put(String key, String payload) {
            }
        };
        ShoppingHttpClient http = fakeHttp(pages);
        return new CellphonesShoppingSource(http, new CellphonesCatalog(http, store), mapper);
    }

    @Test
    void cellphonesOpensOnlyMatchingPagesAndReadsSpecs() {
        String site = "https://cellphones.com.vn/";
        // Trang iphone-15 không ghi dung lượng trong đường dẫn; mọi trang khác mà bị gọi thì test sẽ lỗi
        SourceResult result = cellphones(
                List.of("iphone-15", "iphone-15-256gb", "iphone-15-pro", "iphone-15-plus", "iphone-15-cu-dep",
                        "op-lung-iphone-15-spigen", "iphone-16"),
                Map.of(site + "iphone-15.html", cellphonesPage("mobile", "iPhone 15 128GB | Chính hãng VN/A", "20990000", "InStock")))
                .search(ProductSpec.parse("iphone 15 128gb"), ItemCondition.NEW);

        assertEquals(1, result.offers().size());
        Offer offer = result.offers().get(0);
        assertEquals(new BigDecimal("20990000"), offer.price());
        assertEquals(128, offer.storageGb());
        assertEquals(5.0, offer.rating());
        assertEquals(19, offer.reviewCount());
        assertNull(offer.soldCount());
        assertTrue(offer.inStock());
    }

    @Test
    void cellphonesUsedCategoryOverridesPageCondition() {
        CellphonesShoppingSource source = cellphones(List.of(), Map.of());
        ProductSpec query = ProductSpec.parse("iphone 15 128gb");
        assertEquals(ItemCondition.USED, source.parsePage(
                cellphonesPage("hang-cu", "iPhone 15 128GB VN/A", "15000000", "InStock"), "u", query).spec().condition());
        assertTrue(source.parsePage(
                cellphonesPage("phu-kien", "iPhone 15 128GB VN/A", "15000000", "InStock"), "u", query).spec().accessory());
    }

    @Test
    void cellphonesPageWithoutPriceIsUnavailable() {
        SourceResult result = cellphones(List.of("iphone-15"), Map.of("https://cellphones.com.vn/iphone-15.html",
                cellphonesPage("mobile", "iPhone 15 128GB", "0", "OutOfStock")))
                .search(ProductSpec.parse("iphone 15 128gb"), ItemCondition.NEW);
        assertTrue(result.offers().isEmpty());
        assertEquals(1, result.unavailable());
    }
}
