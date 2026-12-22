package com.dev.shopping;

import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tìm sản phẩm cho cả Thế Giới Di Động và Điện Máy Xanh. Hai trang cùng công ty, dùng chung đường dẫn sản phẩm;
 * trang tìm kiếm của TGDĐ trả về rỗng (tải bằng JavaScript) nên chỉ hỏi Điện Máy Xanh.
 */
@Component
@RequiredArgsConstructor
class MwgSearch {

    static final String SITE = "https://www.dienmayxanh.com/";
    private static final Pattern PRODUCT = Pattern.compile("^(?:" + Pattern.quote(SITE) + "|/)(?:dien-thoai|dtdd|(laptop))/([a-z0-9-]+)(?:[?#].*)?$");

    private final ShoppingHttpClient http;

    /** Hai trang được tìm cùng lúc với cùng câu hỏi, nên giữ lại trang kết quả gần nhất để chỉ gọi một lần. */
    private String lastUrl;
    private String lastHtml;
    private long lastAt;

    record Product(String slug, boolean laptop) {
    }

    /**
     * Sản phẩm khớp: máy còn bán đứng trước, rồi tới đúng phiên bản và tên gọn nhất.
     * Giá trên thẻ hay lệch với trang sản phẩm nên chỉ dùng để biết máy còn bán không (0 là đã ngừng).
     */
    List<Product> find(ProductSpec query) {
        record Ranked(Product product, boolean stopped, boolean unsure, int extraWords) {
        }
        Map<Product, String> names = new LinkedHashMap<>();
        Set<Product> stopped = new HashSet<>();
        for (Element link : Jsoup.parse(page(query)).select("a[href]")) {
            Matcher m = PRODUCT.matcher(link.attr("href"));
            if (m.matches()) {
                // Kết quả chỉ có một dòng máy thì ĐMX chuyển thẳng sang trang đó, khi ấy chỉ còn tên trong đường dẫn
                String name = link.hasAttr("data-name") ? link.attr("data-name") : m.group(2).replace('-', ' ');
                Product product = new Product(m.group(2), m.group(1) != null);
                if (link.attr("data-price").matches("0(\\.0+)?")) {
                    stopped.add(product);
                }
                names.merge(product, name, (a, b) -> link.hasAttr("data-name") ? b : a);
            }
        }
        return names.entrySet().stream()
                .map(e -> {
                    ProductSpec spec = ProductSpec.parse(e.getValue());
                    ProductMatcher.Match match = ProductMatcher.match(query, spec);
                    return match == ProductMatcher.Match.NO ? null : new Ranked(e.getKey(), stopped.contains(e.getKey()),
                            match == ProductMatcher.Match.UNSURE, spec.modelTokens().size());
                })
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Ranked::stopped).thenComparing(Ranked::unsure).thenComparingInt(Ranked::extraWords))
                .map(Ranked::product)
                .toList();
    }

    private synchronized String page(ProductSpec query) {
        // Tên trên trang ghi "Ultra 5", "i5"; thêm chữ "core" là không ra kết quả nào
        String words = query.searchText().replaceAll("\\bcore (?=ultra|i\\d)", "");
        String url = SITE + "tim-kiem?key=" + URLEncoder.encode(words, StandardCharsets.UTF_8);
        if (!url.equals(lastUrl) || System.nanoTime() - lastAt > 60_000_000_000L) {
            lastHtml = http.get(url);
            lastUrl = url;
            lastAt = System.nanoTime();
        }
        return lastHtml;
    }
}
