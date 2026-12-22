package com.dev.shopping;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Phần chung của các trang chọn sản phẩm từ sitemap rồi đọc giá trên trang sản phẩm. */
abstract class SitemapShoppingSource implements ShoppingSource {

    private static final int MAX_PAGES = 10;
    private static final int MAX_ROUNDS = 3;
    private static final int PARALLEL_PAGES = 3;
    private static final Duration SKIP_STOPPED = Duration.ofHours(24);

    private final ShoppingHttpClient http;
    private final SitemapCatalog catalog;

    /** Trang đã ngừng bán, khỏi mở lại trong 24 giờ. */
    private final Map<String, Instant> stopped = new ConcurrentHashMap<>();

    SitemapShoppingSource(ShoppingHttpClient http, SitemapCatalog catalog) {
        this.http = http;
        this.catalog = catalog;
    }

    abstract List<String> sitemapUrls();

    /** Sitemap con cần tải khi {@link #sitemapUrls()} là mục lục. */
    Pattern sitemapParts() {
        return null;
    }

    /** Địa chỉ sản phẩm trong sitemap; nhóm số 1 là phần đường dẫn cần giữ. */
    abstract Pattern productUrl();

    abstract String url(String path);

    /** Đường dẫn có ghi máy cũ hay không. false: phải mở trang mới biết. */
    boolean conditionInPath() {
        return true;
    }

    /**
     * offers: phiên bản khớp với câu tìm. stopped: đúng máy nhưng không còn bán.
     * versionUrls: trang của dung lượng khác cùng máy, vì sitemap có lúc ghi thiếu.
     */
    record Page(List<Offer> offers, boolean stopped, List<String> versionUrls) {
    }

    abstract Page parsePage(String html, String url, ProductSpec query);

    @Override
    public SourceResult search(ProductSpec query, ItemCondition condition) {
        Set<String> found = new LinkedHashSet<>();
        List<String> paths = catalog.products(code() + ":products", sitemapUrls(), sitemapParts(), productUrl());
        addCandidates(found, paths, query, condition);
        if (!conditionInPath()) {
            addCandidates(found, paths, query, condition == ItemCondition.NEW ? ItemCondition.USED : ItemCondition.NEW);
        }

        int unavailable = 0;
        List<String> urls = new ArrayList<>();
        for (String url : found) {
            if (isStopped(url)) {
                unavailable++;
            } else {
                urls.add(url);
            }
        }
        // Sitemap có trang còn ghi nhiều máy đã gỡ: gặp trang ngừng bán thì mở tiếp trang khác thay vào
        List<Page> pages = new ArrayList<>();
        int opened = 0;
        int selling = 0;
        for (int round = 0; round < MAX_ROUNDS && selling < MAX_PAGES && opened < urls.size(); round++) {
            List<String> batch = urls.subList(opened, Math.min(urls.size(), opened + MAX_PAGES - selling));
            opened += batch.size();
            pages.addAll(load(batch, query));
            selling = (int) pages.stream().filter(page -> !page.stopped()).count();
        }
        List<String> more = pages.stream().map(Page::versionUrls).flatMap(Collection::stream).distinct()
                .filter(url -> !found.contains(url) && !isStopped(url))
                .limit(MAX_PAGES - selling).toList();
        pages.addAll(load(more, query));

        List<Offer> offers = new ArrayList<>();
        for (Page page : pages) {
            page.offers().stream().filter(offer -> offer.condition() == condition).forEach(offers::add);
            unavailable += page.stopped() ? 1 : 0;
        }
        return new SourceResult(offers, unavailable);
    }

    private void addCandidates(Set<String> found, List<String> paths, ProductSpec query, ItemCondition condition) {
        Map<String, List<String>> bySlug = new LinkedHashMap<>();
        paths.forEach(path -> bySlug.computeIfAbsent(slug(path), k -> new ArrayList<>()).add(path));
        CellphonesShoppingSource.candidates(query, condition, List.copyOf(bySlug.keySet()))
                .forEach(slug -> bySlug.get(slug).forEach(path -> found.add(url(path))));
    }

    /** Bỏ mã nội bộ ở cuối đường dẫn: "--s260102080" (Phong Vũ), "-pid355086" (Viettel Store), "-ltau1043" (HACOM). */
    private static String slug(String path) {
        return path.substring(path.lastIndexOf('/') + 1).replaceFirst("(?:--[ps]\\d+|-pid\\d+|-lt[a-z]{2}\\d{4})$", "");
    }

    private List<Page> load(List<String> urls, ProductSpec query) {
        return PageLoader.load(urls, PARALLEL_PAGES, url -> {
            Page page;
            try {
                page = parsePage(http.get(url), url, query);
            } catch (PageGoneException e) {
                page = new Page(List.of(), true, List.of());
            }
            if (page.stopped()) {
                stopped.put(url, Instant.now().plus(SKIP_STOPPED));
            }
            return page;
        });
    }

    private boolean isStopped(String url) {
        Instant until = stopped.get(url);
        return until != null && until.isAfter(Instant.now());
    }

    /** Nhãn phiên bản ("512GB", "10CPU 8GPU 16GB 512GB") có đúng dung lượng đang tìm không. */
    static boolean wantedVersion(ProductSpec query, String label) {
        ProductSpec version = ProductSpec.parse(label);
        return (query.storageGb() == null || query.storageGb().equals(version.storageGb()))
                && (query.ramGb() == null || version.ramGb() == null || query.ramGb().equals(version.ramGb()));
    }

    Offer offer(ProductPage page, String name, String url, BigDecimal price, BigDecimal original, ProductSpec spec,
                String option, boolean inStock, ProductMatcher.Match match) {
        return new Offer(code(), displayName(), name, url, page.image(), price, ProductPage.higher(original, price),
                spec.storageGb(), spec.ramGb(), spec.cpu(), spec.gpu(), spec.fiveG(), option, spec.condition(),
                page.rating(), page.reviewCount(), null, null, inStock, displayName(), true,
                match == ProductMatcher.Match.EXACT);
    }
}
