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

    private static String fptPage(String title, String details, String streamed) {
        return """
                <html><h1>%s</h1><script type="application/ld+json">{"@type":"Product","name":"x","image":"https://cdn2.fptshop.com.vn/a.png",
                "aggregateRating":{"ratingValue":"4.9","reviewCount":893},"additionalProperty":[%s],
                "offers":{"price":47990000,"availability":"https://schema.org/InStock"}}</script>
                <script>self.__next_f.push([1,"%s"])</script></html>""".formatted(title, details, streamed);
    }

    private static String fptSku(String code, String name, String colour, String storage, int stock, int price) {
        String full = name + " " + storage;
        return ("{\"code\":\"" + code + "\",\"name\":\"" + full + " " + colour + "\",\"displayName\":\"" + full
                + "\",\"slug\":\"dien-thoai/samsung-galaxy-s26-ultra?sku=" + code + "\",\"units\":[{\"code\":8}],\"inventory\":" + stock
                + ",\"price\":" + price + "},").replace("\"", "\\\"");
    }

    private FptShoppingSource fpt(Map<String, String> pages) {
        return new FptShoppingSource(fakeHttp(pages), catalog(pages), mapper);
    }

    private static SitemapCatalog catalog(Map<String, String> pages) {
        return new SitemapCatalog(fakeHttp(pages), new ShoppingCacheStore() {
            @Override
            public Optional<Entry> get(String key) {
                return Optional.empty();
            }

            @Override
            public void put(String key, String payload) {
            }
        });
    }

    @Test
    void fptReadsPriceAndStockOfTheWantedVersion() {
        String site = "https://fptshop.com.vn/";
        String name = "Samsung Galaxy S26 Ultra 5G 12GB";
        SourceResult result = fpt(Map.of(
                site + "products/sitemap-dien-thoai.xml", "<loc>" + site + "dien-thoai/samsung-galaxy-s26-ultra</loc>"
                        + "<loc>" + site + "dien-thoai/samsung-galaxy-s26</loc><loc>" + site + "dien-thoai/iphone-17</loc>",
                site + "dien-thoai/samsung-galaxy-s26-ultra", fptPage(name + " 256GB",
                        "{\"name\":\"RAM\",\"value\":\"12 GB\"}",
                        "[" + fptSku("00925456", name, "Đen", "256GB", 0, 30990000) + fptSku("00925452", name, "Tím", "256GB", 326, 31990000)
                                + fptSku("00925455", name, "Xanh", "512GB", 23, 35990000))))
                .search(ProductSpec.parse("samsung galaxy s26 ultra 256gb"), ItemCondition.NEW);

        assertEquals(1, result.offers().size());
        Offer offer = result.offers().get(0);
        assertEquals(new BigDecimal("31990000"), offer.price()); // màu rẻ hơn đã hết hàng
        assertEquals("Tím", offer.option());
        assertEquals(326, offer.stockQuantity());
        assertEquals(12, offer.ramGb());
        assertEquals(893, offer.reviewCount());
        assertEquals(site + "dien-thoai/samsung-galaxy-s26-ultra?sku=00925452", offer.url());
        assertTrue(offer.versionConfirmed());
    }

    @Test
    void fptLaptopReadsSpecsFromHeading() {
        List<Offer> offers = fpt(Map.of()).parsePage(fptPage(
                "Laptop Asus TUF Gaming A14 FA401UH-RG001W R7 260/AI/16GB/512GB/14\"2.5K/Nvidia GeForce RTX5050 8GB/Win11",
                "{\"name\":\"RAM\",\"value\":\"16 GB\"}", "x"), "u", ProductSpec.parse("asus tuf gaming a14")).offers();
        assertEquals(1, offers.size());
        assertEquals(new BigDecimal("47990000"), offers.get(0).price());
        assertEquals(16, offers.get(0).ramGb());
        assertEquals(512, offers.get(0).storageGb());
        assertEquals("RTX 5050", offers.get(0).gpu());
        assertNull(offers.get(0).stockQuantity());

        // Khác card là khác máy, không phải máy đã ngừng bán
        FptShoppingSource.Page other = fpt(Map.of()).parsePage(fptPage("Laptop Asus TUF Gaming A14 16GB/512GB/RTX5050 8GB",
                "", "x"), "u", ProductSpec.parse("asus tuf gaming a14 rtx 4050"));
        assertTrue(other.offers().isEmpty());
        assertFalse(other.stopped());
    }

    private static String mwgPage(String title, String storage, String jsonLdPrice, String shownPrice) {
        return """
                <html><h1>%s</h1><script type="application/ld+json">{"@type":"ProductGroup","name":"x",
                "aggregateRating":{"ratingValue":4.9,"reviewCount":13},
                "additionalProperty":[{"name":"RAM","value":"12 GB"},{"name":"<a href=\\"/x\\">Dung lượng lưu trữ</a>","value":"%s"}],
                "hasVariant":[{"image":[{"url":"https://cdn.tgdd.vn/a.jpg"}],"offers":{"price":%s,"availability":"https://schema.org/InStock"}},
                {"url":"https://www.dienmayxanh.com/dien-thoai/khac"}]}</script>
                <div><div class="a">Tạm tính</div><div class="b">%s</div></div><span>Đã bán 30,8k</span></html>"""
                .formatted(title, storage, jsonLdPrice, shownPrice);
    }

    private static final String DMX = "https://www.dienmayxanh.com/";
    private static final String S26 = "samsung-galaxy-s26-ultra-12gb-256gb";
    private static final String DMX_RESULTS = """
            <a href='/dien-thoai/samsung-galaxy-s26-ultra-12gb-512gb' data-name="&#x110;i&#x1EC7;n tho&#x1EA1;i Samsung Galaxy S26 Ultra 5G 12GB/512GB" data-price="34550000.0"></a>
            <a href='/dien-thoai/samsung-galaxy-s26-ultra-12gb-256gb' data-name="Điện thoại Samsung Galaxy S26 Ultra 5G 12GB/256GB" data-price="30670000.0"></a>
            <a href='/dien-thoai/samsung-galaxy-s26-12gb-256gb' data-name="Điện thoại Samsung Galaxy S26 5G 12GB/256GB"></a>
            <a href='/mieng-dan-man-hinh/mieng-dan-s26-ultra' data-name="Miếng dán Galaxy S26 Ultra"></a>""";

    @Test
    void mwgUsesThePriceShownToTheBuyerOnBothSites() {
        String page = mwgPage("Điện thoại Samsung Galaxy S26 Ultra 5G 12GB/256GB", "256 GB", "34170000", "31.990.000<!-- --> đ");
        ShoppingHttpClient http = fakeHttp(Map.of(DMX + "tim-kiem?key=", DMX_RESULTS, DMX + "dien-thoai/" + S26, page,
                "https://www.thegioididong.com/dtdd/" + S26, page));
        MwgSearch search = new MwgSearch(http);
        for (ShoppingSource source : List.of(new DmxShoppingSource(http, search, mapper), new TgddShoppingSource(http, search, mapper, 0))) {
            SourceResult result = source.search(ProductSpec.parse("samsung s26 ultra 256gb"), ItemCondition.NEW);
            assertEquals(1, result.offers().size(), source.code());
            Offer offer = result.offers().get(0);
            assertEquals(new BigDecimal("31990000"), offer.price());
            assertEquals(256, offer.storageGb());
            assertEquals(12, offer.ramGb());
            assertEquals(30_800, offer.soldCount());
            assertEquals("https://cdn.tgdd.vn/a.jpg", offer.imageUrl());
            assertTrue(offer.inStock());
            assertTrue(offer.versionConfirmed());
        }
    }

    @Test
    void mwgReadsLinksWhenSearchJumpsToTheProductPage() {
        String links = "<a href=\"/dien-thoai/iphone-17-pro-max\"></a><a href=\"" + DMX + "dien-thoai/iphone-17-pro-max-512gb?x=1\"></a>"
                + "<a href=\"/dien-thoai/iphone-17-pro\"></a><a href=\"/kinh-nghiem-hay/iphone-17-pro-max-1\"></a>";
        MwgSearch search = new MwgSearch(fakeHttp(Map.of(DMX, links)));
        assertEquals(List.of("iphone-17-pro-max"), search.find(ProductSpec.parse("iphone 17 pro max 256gb")).stream()
                .map(MwgSearch.Product::slug).toList());
        assertEquals(2, search.find(ProductSpec.parse("iphone 17 pro max")).size());
    }

    @Test
    void mwgSearchDropsTheWordCoreAndOpensSellingProductsFirst() {
        MwgSearch search = new MwgSearch(fakeHttp(Map.of(DMX + "tim-kiem?key=asus+vivobook+s14+ultra+5", """
                <a href='/laptop/asus-s3407ca-cu' data-name="Laptop Asus Vivobook S14 S3407CA (Ultra 5 225H, 16GB, 512GB)" data-price="0"></a>
                <a href='/laptop/asus-s3407ca-ly095ws' data-name="Laptop Asus Vivobook S14 S3407CA - LY095WS (Ultra 5 225H, 16GB, 512GB, Win11)" data-price="25990000.0"></a>""")));
        assertEquals(List.of("asus-s3407ca-ly095ws", "asus-s3407ca-cu"),
                search.find(ProductSpec.parse("asus vivobook s14 ultra 5 16gb 512gb")).stream().map(MwgSearch.Product::slug).toList());
    }

    @Test
    void mwgReadsLandingPageOfFlagships() {
        String html = """
                <script type="application/ld+json">{"@type":"ProductGroup","name":"Điện thoại OPPO Find X10 5G",
                "additionalProperty":[{"name":"RAM","value":"12 GB"},{"name":"Dung lượng lưu trữ","value":"256 GB"}],
                "hasVariant":[{"name":"OPPO Find X10 5G 12GB/256GB Titan","offers":{"price":31290000,"availability":"https://schema.org/InStock"}}]}</script>
                <p><span>Giá:</span><span>34.990.000₫</span></p>""";
        DmxShoppingSource source = new DmxShoppingSource(fakeHttp(Map.of()), null, mapper);
        ProductSpec query = ProductSpec.parse("oppo find x10 256gb");
        Offer offer = source.parsePage(html, "u", query).offer();
        assertEquals(new BigDecimal("34990000"), offer.price());
        assertEquals(256, offer.storageGb());
        // Còn bán mà không đọc được giá thì báo lỗi, không được coi là đã ngừng bán
        assertThrows(com.dev.engine.ScrapeFailedException.class,
                () -> source.parsePage(html.replace("Giá:", ""), "u", query));
    }

    @Test
    void mwgPageWithoutShownPriceIsUnavailable() {
        String url = DMX + "dien-thoai/" + S26;
        ShoppingHttpClient http = fakeHttp(Map.of(DMX + "tim-kiem?key=", DMX_RESULTS, url,
                mwgPage("Điện thoại Samsung Galaxy S26 Ultra 5G 12GB/256GB", "256 GB", "0", "").replace("InStock", "OutOfStock")));
        SourceResult result = new DmxShoppingSource(http, new MwgSearch(http), mapper)
                .search(ProductSpec.parse("samsung s26 ultra 256gb"), ItemCondition.NEW);
        assertTrue(result.offers().isEmpty());
        assertEquals(1, result.unavailable());
    }

    private static String clickbuyPage(String title, String shown) {
        return """
                <html><h1>%s</h1><script type="application/ld+json">{"@type":"Product","offers":{"price":"23990000",
                "availability":"https://schema.org/InStock"},}</script>%s
                <a class="cb-picktile" href="/iphone-16-pro-max-cu.html"><span>256GB</span></a>
                <a class="cb-picktile" href="/iphone-16-pro-max-512gb-cu.html"><span>512GB</span></a></html>"""
                .formatted(title, shown.isEmpty() ? "" : "<strong data-cb-price>" + shown + "</strong>");
    }

    @Test
    void clickbuyUsesShownPriceAndFollowsOtherVersions() {
        String site = "https://clickbuy.com.vn/";
        // JSON-LD của trang thật có lúc sai cú pháp và sai giá; bản 512GB không có trong sitemap
        Map<String, String> pages = Map.of(
                site + "sitemap-product.xml", "<loc>" + site + "iphone-16-pro-max-cu.html</loc><loc>" + site
                        + "iphone-16-pro-max.html</loc><loc>" + site + "op-lung-iphone-16-pro-max-cu.html</loc>",
                site + "iphone-16-pro-max-cu.html", clickbuyPage("iPhone 16 Pro Max Cũ 256GB cũ đẹp 99%", "22.490.000₫"),
                site + "iphone-16-pro-max-512gb-cu.html", clickbuyPage("iPhone 16 Pro Max 512GB cũ đẹp 99%", "25.490.000₫")
                        .replace("InStock", "PreOrder"));
        ClickbuyShoppingSource source = new ClickbuyShoppingSource(fakeHttp(pages), catalog(pages), mapper);

        Offer first = source.search(ProductSpec.parse("iphone 16 pro max 256gb"), ItemCondition.USED).offers().get(0);
        assertEquals(new BigDecimal("22490000"), first.price());
        assertEquals(ItemCondition.USED, first.condition());
        assertTrue(first.inStock());

        List<Offer> larger = source.search(ProductSpec.parse("iphone 16 pro max 512gb"), ItemCondition.USED).offers();
        assertEquals(1, larger.size());
        assertEquals(new BigDecimal("25490000"), larger.get(0).price());
        assertFalse(larger.get(0).inStock());

        SitemapShoppingSource.Page stopped = source.parsePage(clickbuyPage("iPhone 17 Pro Max 1TB Chính hãng", ""), "u",
                ProductSpec.parse("iphone 17 pro max 1tb"));
        assertTrue(stopped.stopped());
    }

    @Test
    void hoangHaReadsThePriceOfThisProductAndSkipsCategoryPages() {
        String site = "https://hoanghamobile.com/";
        String related = "<a href=\"/dien-thoai/iphone-17\">iPhone 17</a><p data-product-price>27.990.000đ</p>";
        Map<String, String> pages = Map.of(
                site + "sitemap.xml", "<loc>" + site + "dien-thoai/iphone-17-pro-max</loc><loc>" + site
                        + "dien-thoai-di-dong/iphone-17-pro-max</loc><loc>" + site + "thay/gx-oled-iphone-17-pro-max</loc>",
                site + "dien-thoai/iphone-17-pro-max", """
                        <h1>iPhone 17 Pro Max 256GB - Chính hãng Apple Việt Nam</h1>
                        <script type="application/ld+json">{"@type":"Product","image":["https://i.hoanghamobile.vn/a.jpg"],
                        "offers":{"price":33490000.0,"availability":"https://schema.org/InStock"},
                        "aggregateRating":{"ratingValue":4.6,"reviewCount":22}}</script>
                        <div data-product-normal-price-row><p data-product-price> 33.490.000đ </p>
                        <span data-product-last-price-value>37.990.000đ</span></div>""" + related,
                site + "dien-thoai-di-dong/iphone-17-pro-max", "<h1>iPhone 17 Pro Max</h1>" + related);
        HoangHaShoppingSource source = new HoangHaShoppingSource(fakeHttp(pages), catalog(pages), mapper);
        SitemapShoppingSource.Page stopped = source.parsePage("<h1>Xiaomi 17T 12GB/256GB</h1><p>Sản phẩm ngừng kinh doanh</p>" + related,
                "u", ProductSpec.parse("xiaomi 17t 256gb"));
        assertTrue(stopped.stopped());
        assertTrue(stopped.offers().isEmpty());
        SourceResult result = source.search(ProductSpec.parse("iphone 17 pro max 256gb"), ItemCondition.NEW);

        assertEquals(1, result.offers().size());
        Offer offer = result.offers().get(0);
        assertEquals(new BigDecimal("33490000"), offer.price());
        assertEquals(new BigDecimal("37990000"), offer.originalPrice());
        assertEquals("https://i.hoanghamobile.vn/a.jpg", offer.imageUrl());
        assertEquals(22, offer.reviewCount());
        assertTrue(offer.inStock());
    }

    private static String dienThoaiHayPage(String title, String condition, String... variants) {
        return """
                <h1>%s</h1><script type="application/ld+json">{"@context":"x","@graph":[{"@type":"Product","name":"x"}]}</script>
                <script type="application/json" data-ds-matrix>{"condition":"%s","variants":[%s]}</script>"""
                .formatted(title, condition, String.join(",", variants));
    }

    private static String variant(String label, int price, String stock) {
        return "{\"label\":\"%s\",\"price\":{\"price\":%d,\"list\":39290000},\"stock\":{\"status\":\"%s\"}}"
                .formatted(label, price, stock);
    }

    @Test
    void dienThoaiHayTreatsActivatedPhonesAsUsed() {
        String site = "https://dienthoaihay.vn/";
        Map<String, String> pages = Map.of(
                site + "sitemaps/san-pham-1.xml", "<loc>" + site + "dien-thoai/apple-iphone-17-pro-max</loc>",
                site + "dien-thoai/apple-iphone-17-pro-max", dienThoaiHayPage("iPhone 17 Pro Max chính hãng Việt Nam siêu lướt", "new",
                        variant("256GB · Trắng", 30290000, "in_stock"), variant("256GB · Cam", 29990000, "in_stock"),
                        variant("256GB · Xanh", 28990000, "coming_soon"), variant("512GB · Cam", 34990000, "out_of_stock")));
        DienThoaiHayShoppingSource source = new DienThoaiHayShoppingSource(fakeHttp(pages), catalog(pages), mapper);
        ProductSpec query = ProductSpec.parse("iphone 17 pro max 256gb");
        assertTrue(source.search(query, ItemCondition.NEW).offers().isEmpty());
        List<Offer> used = source.search(query, ItemCondition.USED).offers();
        assertEquals(1, used.size());
        assertEquals(new BigDecimal("29990000"), used.get(0).price());
        assertEquals("Cam", used.get(0).option());
        assertTrue(used.get(0).versionConfirmed());

        // Cùng một trang có cả máy chưa kích hoạt (mới) và đã kích hoạt
        List<Offer> both = source.parsePage(dienThoaiHayPage("iPhone 13 chính hãng VN/A siêu lướt", "new",
                variant("128GB / Chưa kích hoạt · Đen", 8190000, "in_stock"), variant("128GB / Đã kích hoạt · Đen", 7990000, "in_stock")),
                "u", ProductSpec.parse("iphone 13 128gb")).offers();
        assertEquals(List.of(ItemCondition.NEW, ItemCondition.USED), both.stream().map(Offer::condition).toList());

        assertTrue(source.parsePage(dienThoaiHayPage("Samsung Galaxy Z Fold3 5G chính hãng", "new",
                variant("12GB / 256GB · Đen", 23990000, "discontinued")), "u", ProductSpec.parse("galaxy z fold 3")).stopped());
    }

    private static String jsonLdPage(String h1, String offers, String extra) {
        return """
                <h1>%s</h1><script type="application/ld+json">{"@type":"Product","name":"x","offers":%s}</script>%s"""
                .formatted(h1, offers, extra);
    }

    private JsonLdShops shops(Map<String, String> pages) {
        return new JsonLdShops(fakeHttp(pages), catalog(pages), mapper);
    }

    @Test
    void phongVuFollowsOnlyDeviceSitemapsAndIgnoresInternalCodes() {
        String site = "https://phongvu.vn/";
        String index = site + "sitemap-collection-products";
        // Sitemap linh kiện mà bị gọi thì test sẽ lỗi
        ShoppingSource source = shops(Map.of(
                index + ".xml", "<loc>" + index + "-4-laptop.xml</loc><loc>" + index + "-4-linh-kien-may-tinh.xml</loc>",
                index + "-4-laptop.xml", "<loc>" + site + "laptop-asus-vivobook-14-x1404va-eb355w--s260102080</loc>",
                site + "laptop-asus-vivobook-14-x1404va-eb355w--s260102080", jsonLdPage(
                        "Laptop Asus Vivobook 14 X1404VA-EB355W (Core 7 150U/ 16GB/ 512GB/ Win 11 Home)",
                        "{\"price\":\"22290000\",\"availability\":\"https://schema.org/InStock\"}", ""))).phongVu();
        assertEquals("phongvu.vn", source.domain());
        Offer offer = source.search(ProductSpec.parse("asus vivobook 14 16gb 512gb"), ItemCondition.NEW).offers().get(0);
        assertEquals(new BigDecimal("22290000"), offer.price());
        assertEquals("Core 7-150U", offer.cpu());
        assertTrue(offer.inStock());
        assertTrue(offer.versionConfirmed());
    }

    @Test
    void thinkProReadsVersionFromTheVersionButton() {
        JsonLdShoppingSource source = (JsonLdShoppingSource) shops(Map.of()).thinkPro();
        Offer offer = source.parsePage(jsonLdPage("Acer Gaming Nitro ProPanel ANV15-52-50RB",
                        "{\"price\":30390000,\"availability\":\"https://schema.org/InStock\"}",
                        "<button><span class=\"text-sm text-default\">Black / Core 5 210H, RTX 4050 6GB, 16GB, 512GB SSD, FHD 180Hz, Windows 11 / Mới, Full box</span></button>"),
                "u", ProductSpec.parse("acer nitro anv15 rtx 4050 16gb 512gb")).offers().get(0);
        assertEquals(16, offer.ramGb());
        assertEquals(512, offer.storageGb());
        assertEquals("RTX 4050", offer.gpu());
        assertTrue(offer.versionConfirmed());
    }

    @Test
    void diDongVietReadsLowestPriceOfUsedPhones() {
        String url = "https://didongviet.vn/may-cu-gia-re/iphone-17-pro-max-512gb-cu-tray-xuoc.html";
        Offer offer = ((JsonLdShoppingSource) shops(Map.of()).diDongViet()).parsePage(jsonLdPage("iPhone 17 Pro Max 512GB",
                "{\"@type\":\"AggregateOffer\",\"lowPrice\":33390000,\"highPrice\":33990000,\"availability\":\"https://schema.org/InStock\"}", ""),
                url, ProductSpec.parse("iphone 17 pro max 512gb")).offers().get(0);
        assertEquals(new BigDecimal("33390000"), offer.price());
        assertEquals(ItemCondition.USED, offer.condition());
    }

    @Test
    void mediaMartKeepsOneColourAndCountsSoldOutPages() {
        String site = "https://mediamart.vn/";
        String slug = site + "smartphones/apple-iphone-17-pro-max-256gb-";
        String inStock = ",\"availability\":\"http://schema.org/InStock\"}";
        SourceResult result = shops(Map.of(
                site + "sitemap_product_ph.xml", "<loc>" + slug + "bac</loc><loc>" + slug + "cam</loc>",
                site + "sitemap_product_pm.xml", "<loc>" + slug + "xanh-dam</loc>",
                site + "sitemap_product_pl.xml", "<loc>" + site + "tivi/lg</loc>",
                slug + "bac", jsonLdPage("Apple iPhone 17 Pro Max 256GB (Bạc)", "{\"price\":\"33490000\"" + inStock, ""),
                slug + "xanh-dam", jsonLdPage("Apple iPhone 17 Pro Max 256GB (Xanh Đậm)", "{\"price\":\"33290000\"" + inStock, ""),
                slug + "cam", "<h1>Apple iPhone 17 Pro Max 256GB (Cam)</h1><b>Tạm Hết</b>")).mediaMart()
                .search(ProductSpec.parse("iphone 17 pro max 256gb"), ItemCondition.NEW);
        assertEquals(List.of(new BigDecimal("33290000")), result.offers().stream().map(Offer::price).toList());
        assertEquals(1, result.unavailable());
    }

    @Test
    void opensMorePagesWhenSitemapStillListsRemovedOnes() {
        String site = "https://mediamart.vn/";
        StringBuilder sitemap = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            sitemap.append("<loc>").append(site).append("laptop/laptop-asus-vivobook-14-gone-").append(i).append("</loc>");
        }
        String live = site + "laptop/laptop-asus-vivobook-14-x1404va";
        Map<String, String> pages = Map.of(
                site + "sitemap_product_ph.xml", sitemap.toString(),
                site + "sitemap_product_pm.xml", "<loc>" + live + "</loc>",
                site + "sitemap_product_pl.xml", "",
                live, jsonLdPage("Laptop Asus Vivobook 14 X1404VA 16GB/512GB",
                        "{\"price\":22290000.0,\"availability\":\"https://schema.org/InStock\"}", ""));
        ShoppingHttpClient http = new ShoppingHttpClient("test") {
            @Override
            public String get(String url) {
                if (!pages.containsKey(url)) {
                    throw new PageGoneException(url);
                }
                return pages.get(url);
            }
        };
        SourceResult result = new JsonLdShops(http, catalog(pages), mapper).mediaMart()
                .search(ProductSpec.parse("asus vivobook 14"), ItemCondition.NEW);
        assertEquals(new BigDecimal("22290000"), result.offers().get(0).price());
        assertEquals(12, result.unavailable());
    }
}
