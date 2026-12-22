package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Trang có giá đúng trong JSON-LD: chỉ khác nhau ở địa chỉ, nên khai báo bằng {@link Shop} trong {@link JsonLdShops}. */
class JsonLdShoppingSource extends SitemapShoppingSource {

    /**
     * @param sitemapParts  sitemap con cần tải nếu {@code sitemaps} là mục lục, null nếu không
     * @param product       địa chỉ sản phẩm; nhóm số 1 là phần nằm giữa tên miền và {@code suffix}
     * @param usedPath      đường dẫn chỉ chứa máy cũ, null nếu không có
     * @param versionText   CSS của dòng ghi cấu hình khi tên sản phẩm không ghi, null nếu không cần
     * @param pagePerColour mỗi màu là một trang, chỉ giữ màu tốt nhất
     */
    record Shop(String code, String name, String site, String suffix, List<String> sitemaps, Pattern sitemapParts,
                Pattern product, String usedPath, String versionText, boolean pagePerColour) {
    }

    private static final Pattern STOPPED = Pattern.compile("(?iu)tạm hết|hết hàng|ngừng kinh doanh");

    private final Shop shop;
    private final ObjectMapper mapper;

    JsonLdShoppingSource(Shop shop, ShoppingHttpClient http, SitemapCatalog catalog, ObjectMapper mapper) {
        super(http, catalog);
        this.shop = shop;
        this.mapper = mapper;
    }

    @Override
    public String code() {
        return shop.code();
    }

    @Override
    public String displayName() {
        return shop.name();
    }

    @Override
    public String domain() {
        return shop.site().replaceFirst("^https://(www\\.)?", "").replaceFirst("/$", "");
    }

    @Override
    List<String> sitemapUrls() {
        return shop.sitemaps();
    }

    @Override
    Pattern sitemapParts() {
        return shop.sitemapParts();
    }

    @Override
    Pattern productUrl() {
        return shop.product();
    }

    @Override
    String url(String path) {
        return shop.site() + path + shop.suffix();
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        SourceResult result = super.search(query, condition);
        if (!shop.pagePerColour()) {
            return result;
        }
        Map<String, Offer> best = new LinkedHashMap<>();
        for (Offer offer : result.offers()) {
            // Laptop thì mỗi trang là một mã máy riêng
            String version = ProductSpec.parse(offer.name()).type() == DeviceType.LAPTOP ? offer.url()
                    : offer.storageGb() + "/" + offer.ramGb();
            best.merge(version, offer, Offer::better);
        }
        return new SourceResult(List.copyOf(best.values()), result.unavailable());
    }

    @Override
    Page parsePage(String html, String url, ProductSpec query) {
        ProductPage page = ProductPage.parseShown(html, url, mapper);
        String name = page.title();
        Element version = shop.versionText() == null ? null : page.document().selectFirst(shop.versionText());
        if (version != null) {
            name += " (" + version.text() + ")";
        }
        JsonNode selling = page.product().path("offers");
        selling = selling.isArray() ? selling.path(0) : selling;
        boolean used = selling.path("itemCondition").asText().endsWith("UsedCondition")
                || (shop.usedPath() != null && url.contains(shop.usedPath()));
        ProductSpec spec = ProductSpec.parse(name).withDetails(
                page.detail("Dung lượng (ROM)", "Bộ nhớ trong", "Dung lượng SSD", "Ổ cứng"),
                page.detail("Dung lượng RAM", "RAM"),
                page.detail("CPU", "Tên bộ vi xử lý", "Dòng CPU", "Công nghệ CPU"),
                page.detail("Chip đồ họa", "Card đồ họa", "Dòng GPU", "Chipset đồ họa"), used);
        Match match = ProductMatcher.match(query, spec);
        if (match == Match.NO) {
            return new Page(List.of(), false, List.of());
        }
        if (page.product().isMissingNode()) {
            if (STOPPED.matcher(page.document().text()).find()) {
                return new Page(List.of(), true, List.of());
            }
            throw new ScrapeFailedException("Trang không có dữ liệu sản phẩm: " + url, null);
        }
        String availability = selling.path("availability").asText();
        BigDecimal price = ProductPage.amount(selling.hasNonNull("price") ? selling.path("price") : selling.path("lowPrice"));
        if (price == null || availability.endsWith("Discontinued")) {
            return new Page(List.of(), true, List.of());
        }
        return new Page(List.of(offer(page, name, url, price, null, spec, null, availability.endsWith("InStock"), match)),
                false, List.of());
    }
}
