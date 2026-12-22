package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import com.dev.shopping.ProductMatcher.Match;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Điện Thoại Hay (dienthoaihay.vn), chỉ bán điện thoại. Một trang chứa mọi dung lượng, màu và hình thức máy.
 * Trang này ghi cả máy đã kích hoạt, "siêu lướt" là hàng mới, ở đây xếp vào máy cũ để không so nhầm với máy nguyên seal.
 */
@Component
public class DienThoaiHayShoppingSource extends SitemapShoppingSource {

    static final String SITE = "https://dienthoaihay.vn/dien-thoai/";
    private static final Pattern PRODUCT = Pattern.compile(Pattern.quote(SITE) + "([a-z0-9-]+)");
    private static final Pattern MEMORY = Pattern.compile("(?i)\\d+\\s*(?:GB|TB)");

    private final ObjectMapper mapper;

    public DienThoaiHayShoppingSource(ShoppingHttpClient http, SitemapCatalog catalog, ObjectMapper mapper) {
        super(http, catalog);
        this.mapper = mapper;
    }

    @Override
    public String code() {
        return "DIENTHOAIHAY";
    }

    @Override
    public String displayName() {
        return "Điện Thoại Hay";
    }

    @Override
    public String domain() {
        return "dienthoaihay.vn";
    }

    @Override
    List<String> sitemapUrls() {
        return List.of("https://dienthoaihay.vn/sitemaps/san-pham-1.xml");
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
    boolean conditionInPath() {
        return false;
    }

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        return query.type() == DeviceType.LAPTOP ? new SourceResult(List.of(), 0) : super.search(query, condition);
    }

    @Override
    Page parsePage(String html, String url, ProductSpec query) {
        ProductPage page = ProductPage.parseShown(html, url, mapper); // máy ngừng bán không có JSON-LD Product
        JsonNode matrix = matrix(page, url);
        ProductSpec base = ProductSpec.parse(page.title());
        String lead = page.document().select(".ds-sf-buy__lead").text().toLowerCase();
        boolean used = "used".equals(matrix.path("condition").asText()) || base.condition() == ItemCondition.USED
                || (lead.contains("đã kích hoạt") && !lead.contains("chưa kích hoạt"));

        Map<String, Offer> cheapest = new LinkedHashMap<>();
        boolean matched = false;
        for (JsonNode variant : matrix.path("variants")) {
            String label = variant.path("label").asText();
            int dot = label.lastIndexOf(" · ");
            String version = dot < 0 ? "" : label.substring(0, dot);
            String colour = dot < 0 ? label : label.substring(dot + 3);
            if (dot < 0 && MEMORY.matcher(label).find()) {
                version = label;
                colour = "";
            }
            ProductSpec memory = ProductSpec.parse(version);
            boolean variantUsed = version.contains("Chưa kích hoạt") ? "used".equals(matrix.path("condition").asText())
                    : used || memory.condition() == ItemCondition.USED;
            ProductSpec spec = base.withMemory(memory.storageGb(), memory.ramGb())
                    .withCondition(variantUsed ? ItemCondition.USED : ItemCondition.NEW);
            Match match = ProductMatcher.match(query, spec);
            if (match == Match.NO) {
                continue;
            }
            matched = true;
            BigDecimal price = ProductPage.money(variant.path("price").path("price"));
            String stock = variant.path("stock").path("status").asText();
            if (price == null || "discontinued".equals(stock)) {
                continue;
            }
            Offer offer = offer(page, (page.title() + " " + version).trim(), url, price,
                    ProductPage.money(variant.path("price").path("list")), spec, colour.isEmpty() ? null : colour,
                    "in_stock".equals(stock), match);
            cheapest.merge(version, offer, Offer::better);
        }
        return new Page(List.copyOf(cheapest.values()), matched && cheapest.isEmpty(), List.of());
    }

    private JsonNode matrix(ProductPage page, String url) {
        Element data = page.document().selectFirst("script[data-ds-matrix]");
        try {
            JsonNode matrix = data == null ? null : mapper.readTree(data.data());
            if (matrix != null && matrix.path("variants").isArray()) {
                return matrix;
            }
        } catch (JsonProcessingException ignored) {
            // báo chung ở dưới
        }
        throw new ScrapeFailedException("Không đọc được bảng phiên bản: " + url, null);
    }
}
