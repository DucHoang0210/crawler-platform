package com.dev.shopping;

import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clickbuy, có cả máy mới và máy cũ. Giá trong JSON-LD có lúc khác giá đang bán (và có trang JSON-LD bị lỗi cú pháp),
 * nên chỉ dùng giá hiện trên trang.
 */
@Component
public class ClickbuyShoppingSource extends SitemapShoppingSource {

    static final String SITE = "https://clickbuy.com.vn/";
    private static final Pattern PRODUCT = Pattern.compile(Pattern.quote(SITE) + "([a-z0-9.-]+)\\.html");
    private static final Pattern AVAILABILITY = Pattern.compile("\"availability\"\\s*:\\s*\"https?://schema\\.org/(\\w+)\"");

    private final ObjectMapper mapper;

    public ClickbuyShoppingSource(ShoppingHttpClient http, SitemapCatalog catalog, ObjectMapper mapper) {
        super(http, catalog);
        this.mapper = mapper;
    }

    @Override
    public String code() {
        return "CLICKBUY";
    }

    @Override
    public String displayName() {
        return "Clickbuy";
    }

    @Override
    public String domain() {
        return "clickbuy.com.vn";
    }

    @Override
    List<String> sitemapUrls() {
        return List.of(SITE + "sitemap-product.xml");
    }

    @Override
    Pattern productUrl() {
        return PRODUCT;
    }

    @Override
    String url(String path) {
        return SITE + path + ".html";
    }

    @Override
    Page parsePage(String html, String url, ProductSpec query) {
        ProductPage page = ProductPage.parseShown(html, url, mapper, ".cb-specs__row", "dt", "dd");
        List<String> versions = page.document().select("a.cb-picktile[href]").stream()
                .filter(tile -> wantedVersion(query, tile.text()))
                .map(tile -> SITE + tile.attr("href").replaceFirst("^(?:" + Pattern.quote(SITE) + "|/)", ""))
                .filter(link -> PRODUCT.matcher(link).matches())
                .toList();
        ProductSpec spec = ProductSpec.parse(page.title()).withDetails(null, null,
                page.detail("CPU", "Vi xử lý"), page.detail("Card đồ hoạ", "Card đồ họa"), false);
        Match match = ProductMatcher.match(query, spec);
        if (match == Match.NO) {
            return new Page(List.of(), false, versions);
        }
        BigDecimal price = page.shownPrice("[data-cb-price]");
        if (price == null) {
            return new Page(List.of(), true, versions);
        }
        // Tồn kho từng cửa hàng nằm ở địa chỉ mà robots.txt cấm, nên "PreOrder" (đặt trước) tính là chưa có hàng
        Matcher availability = AVAILABILITY.matcher(html);
        boolean inStock = availability.find() && "InStock".equals(availability.group(1));
        return new Page(List.of(offer(page, page.title(), url, price, page.shownPrice("[data-cb-price-old]"), spec,
                null, inStock, match)), false, versions);
    }
}
