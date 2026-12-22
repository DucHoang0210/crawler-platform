package com.dev.shopping;

import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

/** Hoàng Hà Mobile. Chỉ có máy mới: kho máy cũ là khu riêng, từng máy một. */
@Component
public class HoangHaShoppingSource extends SitemapShoppingSource {

    static final String SITE = "https://hoanghamobile.com/";
    private static final Pattern PRODUCT = Pattern.compile(
            Pattern.quote(SITE) + "((?:dien-thoai-di-dong|dien-thoai|laptop|lap-top)/[a-z0-9-]+)");

    private final ObjectMapper mapper;

    public HoangHaShoppingSource(ShoppingHttpClient http, SitemapCatalog catalog, ObjectMapper mapper) {
        super(http, catalog);
        this.mapper = mapper;
    }

    @Override
    public String code() {
        return "HOANGHA";
    }

    @Override
    public String displayName() {
        return "Hoàng Hà Mobile";
    }

    @Override
    public String domain() {
        return "hoanghamobile.com";
    }

    @Override
    List<String> sitemapUrls() {
        return List.of(SITE + "sitemap.xml");
    }

    @Override
    Pattern productUrl() {
        return PRODUCT;
    }

    @Override
    String url(String path) {
        return SITE + path;
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        return condition == ItemCondition.NEW ? super.search(query, condition) : new SourceResult(List.of(), 0);
    }

    @Override
    Page parsePage(String html, String url, ProductSpec query) {
        ProductPage page = ProductPage.parseShown(html, url, mapper, "tr:has(th[scope=row])", "th", "td");
        boolean stopped = page.document().text().contains("Sản phẩm ngừng kinh doanh");
        if (page.product().isMissingNode() && !stopped) {
            return new Page(List.of(), false, List.of()); // sitemap để lẫn trang danh mục với trang sản phẩm
        }
        List<String> versions = page.document().select("a[data-product-version][href]").stream()
                .filter(link -> wantedVersion(query, link.select("strong").text()))
                .map(link -> SITE + link.attr("href").replaceFirst("^(?:" + Pattern.quote(SITE) + "|/)", ""))
                .filter(link -> PRODUCT.matcher(link).matches())
                .toList();
        ProductSpec spec = ProductSpec.parse(page.title()).withDetails(null, null,
                page.detail("Công nghệ CPU"), page.detail("Card đồ hoạ rời", "Card đồ họa rời", "Card đồ hoạ", "Card đồ họa"), false);
        Match match = ProductMatcher.match(query, spec);
        if (match == Match.NO) {
            return new Page(List.of(), false, versions);
        }
        if (stopped) {
            return new Page(List.of(), true, versions); // giá còn trên trang là của máy khác
        }
        String availability = page.product().path("offers").path("availability").asText();
        // Phần còn lại của trang cũng có giá, nhưng là của máy khác
        BigDecimal price = page.shownPrice("[data-product-normal-price-row] [data-product-price]");
        if (price == null) {
            price = ProductPage.money(page.product().path("offers").path("price"));
        }
        if (price == null || availability.endsWith("Discontinued")) {
            return new Page(List.of(), true, versions);
        }
        return new Page(List.of(offer(page, page.title(), url, price,
                page.shownPrice("[data-product-normal-price-row] [data-product-last-price-value]"), spec, null,
                availability.endsWith("InStock"), match)), false, versions);
    }
}
