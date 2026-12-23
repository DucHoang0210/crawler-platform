package com.dev.service;

import com.dev.domain.CompetitorListing;
import com.dev.domain.Product;
import com.dev.dto.PriceResultResponse;
import com.dev.dto.ProductScanReport;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.ProductRepository;
import com.dev.scheduler.ProductScanJobHandler;
import com.dev.service.ShoppingSearchService.ShoppingSearchResponse;
import com.dev.service.ShoppingSearchService.SourceReport;
import com.dev.service.ShoppingSearchService.SourceStatus;
import com.dev.shopping.DeviceType;
import com.dev.shopping.ItemCondition;
import com.dev.shopping.Offer;
import com.dev.shopping.OfferComparer;
import com.dev.shopping.OfferGroup;
import com.dev.shopping.ProductSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;

/** Cào một sản phẩm: tìm nó trên mọi trang bán hàng, rồi đọc cả các link người dùng tự dán. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductScanService implements ProductScanJobHandler {

    /** Bấm cào hai lần liền thì không hỏi lại các trang; lịch mỗi giờ thì luôn lấy giá mới. */
    static final Duration MAX_AGE = Duration.ofMinutes(5);
    private static final Duration LOCK_TTL = Duration.ofMinutes(10);
    /** Nhiều sản phẩm cùng đặt 8 giờ thì xếp hàng, để không dồn yêu cầu lên các trang bán hàng. */
    private static final Semaphore RUNNING = new Semaphore(2, true);
    /** Kết quả lần này là dữ liệu thật của trang, không phải bản lưu cũ. */
    private static final Set<SourceStatus> READ = EnumSet.of(SourceStatus.LIVE, SourceStatus.CACHED);

    private final TenantExecutionService tenantExecutionService;
    private final PriceMonitorLockService lockService;
    private final ShoppingSearchService shoppingSearchService;
    private final PriceMonitorService priceMonitorService;
    private final PriceMonitorJobExecutor listingExecutor;
    private final ProductRepository productRepository;
    private final CompetitorListingRepository listingRepository;

    /** Vì sao tên này không tự quét được, null nếu quét được. */
    public static String autoScanProblem(String productName) {
        String problem = ShoppingSearchService.problem(productName);
        if (problem != null) {
            return problem;
        }
        ProductSpec spec = ProductSpec.parse(productName);
        boolean unknown = spec.type() == DeviceType.UNKNOWN && spec.brand() == null
                && spec.cpu() == null && spec.storageGb() == null;
        return unknown ? "Tên này không giống điện thoại hoặc laptop nên chỉ theo dõi được qua link" : null;
    }

    @Override
    @CacheEvict(cacheNames = "products", key = "#schemaName")
    public void executeProduct(String schemaName, Long productId) {
        if (run(schemaName, productId) == null) {
            log.info("Bỏ qua lịch cào vì sản phẩm đang được cào. schema={}, productId={}", schemaName, productId);
        }
    }

    @CacheEvict(cacheNames = "products", key = "#schemaName")
    public ProductScanReport scan(String schemaName, Long productId) {
        ProductScanReport report = run(schemaName, productId);
        if (report == null) {
            throw new IllegalStateException("Sản phẩm này đang được cào, hãy đợi một chút");
        }
        return report;
    }

    /** @return null khi một lần cào khác của sản phẩm này đang chạy */
    private ProductScanReport run(String schemaName, Long productId) {
        RUNNING.acquireUninterruptibly();
        try {
            String target = "product:" + productId;
            String token = lockService.tryLock(schemaName, target, LOCK_TTL);
            if (token == null) {
                return null;
            }
            try {
                return scanAll(schemaName, productId);
            } finally {
                lockService.unlock(schemaName, target, token);
            }
        } finally {
            RUNNING.release();
        }
    }

    private ProductScanReport scanAll(String schemaName, Long productId) {
        Product product = tenantExecutionService.execute(schemaName, () -> requireProduct(productId));

        ProductScanReport shops = new ProductScanReport(0, List.of(), false, null);
        if (product.isAutoScan() && autoScanProblem(product.getProductName()) == null) {
            // Hỏi các trang mất tới một phút nên làm ngoài transaction
            ShoppingSearchResponse found = shoppingSearchService.search(product.getProductName(),
                    ItemCondition.valueOf(product.getItemCondition()), MAX_AGE);
            shops = tenantExecutionService.execute(schemaName, () -> save(product, found));
        }

        List<CompetitorListing> links = tenantExecutionService.execute(schemaName, () ->
                listingRepository.findByProductIdAndActiveTrue(productId).stream()
                        .filter(l -> !l.isAutoTracked()).toList());
        int updated = shops.updated();
        List<String> failed = new ArrayList<>(shops.failed());
        for (CompetitorListing link : links) {
            if (readLink(schemaName, link)) {
                updated++;
            } else {
                failed.add(link.getCompetitorName());
            }
        }

        String message = shops.message();
        tenantExecutionService.execute(schemaName, () -> {
            Product current = requireProduct(productId);
            current.setLastScannedAt(LocalDateTime.now());
            current.setLastScanMessage(message);
            productRepository.save(current);
        });
        return new ProductScanReport(updated, failed, shops.chooseVersion(), message);
    }

    private boolean readLink(String schemaName, CompetitorListing link) {
        try {
            listingExecutor.execute(schemaName, link.getId());
            return tenantExecutionService.execute(schemaName, () -> listingRepository.findById(link.getId())
                    .map(l -> "SUCCESS".equals(l.getLastCrawlStatus())).orElse(false));
        } catch (RuntimeException e) {
            log.warn("Không đọc được {}: {}", link.getProductUrl(), e.getMessage());
            tenantExecutionService.execute(schemaName, () -> listingRepository.findById(link.getId())
                    .ifPresent(l -> fail(l, "FAILED", e.getMessage())));
            return false;
        }
    }

    private ProductScanReport save(Product scanned, ShoppingSearchResponse found) {
        Product product = requireProduct(scanned.getId());
        if (!product.getProductName().equals(scanned.getProductName())
                || !product.getItemCondition().equals(scanned.getItemCondition())) {
            return new ProductScanReport(0, List.of(), false, "Sản phẩm vừa được sửa trong lúc cào, hãy cào lại");
        }

        Map<String, SourceReport> sources = found.sources().stream()
                .collect(Collectors.toMap(SourceReport::source, s -> s));
        List<CompetitorListing> all = listingRepository.findByProductId(product.getId());
        Map<String, CompetitorListing> tracked = all.stream().filter(CompetitorListing::isAutoTracked)
                .collect(Collectors.toMap(CompetitorListing::getPlatform, l -> l));

        Set<String> knownUrls = tracked.values().stream().filter(l -> l.getLastEffectivePrice() != null)
                .map(l -> pageOf(l.getProductUrl())).collect(Collectors.toSet());
        OfferGroup group = chooseVersion(found.groups(), product.getComparedVersion(), knownUrls);

        if (group == null && !found.groups().isEmpty()) {
            // Đoán bừa sẽ so giá 128GB với 256GB, nên để người dùng chọn
            return new ProductScanReport(0, List.of(), true, product.getComparedVersion() == null
                    ? "Tìm thấy " + found.groups().size() + " phiên bản, hãy chọn phiên bản muốn so sánh"
                    : "Không còn thấy phiên bản \"" + product.getComparedVersion() + "\", hãy chọn lại");
        }

        Map<String, Offer> best = group == null ? Map.of() : OfferComparer.bestPerShop(group);
        // Lần đầu người dùng đang nhìn kết quả; báo mười trang cùng rẻ hơn chỉ làm phiền
        boolean firstScan = product.getLastScannedAt() == null;
        Set<String> links = all.stream().filter(l -> !l.isAutoTracked())
                .map(l -> pageOf(l.getProductUrl())).collect(Collectors.toCollection(HashSet::new));

        int updated = 0;
        List<String> failed = new ArrayList<>();
        Map<String, CompetitorListing> untouched = new HashMap<>(tracked);
        for (Offer offer : best.values()) {
            SourceReport source = sources.get(offer.source());
            CompetitorListing listing = tracked.get(offer.source());
            if (!READ.contains(source.status()) || (listing != null && !listing.getActive())) {
                continue;
            }
            if (listing == null) {
                if (links.contains(pageOf(offer.url()))) {
                    continue; // người dùng đã tự dán đúng link này
                }
                listing = CompetitorListing.builder().productId(product.getId()).platform(offer.source())
                        .active(true).autoTracked(true).build();
            }
            untouched.remove(offer.source());
            if (!alreadySaved(listing, source.fetchedAt())) {
                saveOffer(product, listing, offer, firstScan);
            }
            updated++;
        }
        for (CompetitorListing listing : untouched.values()) {
            if (!listing.getActive()) {
                continue;
            }
            SourceReport source = sources.get(listing.getPlatform());
            boolean read = source != null && READ.contains(source.status());
            if (!read) {
                failed.add(listing.getCompetitorName());
            }
            fail(listing, read ? "NOT_FOUND" : "FAILED", read
                    ? "Lần cào gần nhất không còn thấy phiên bản này trên trang"
                    : source == null || source.message() == null ? "Không hỏi được trang này" : source.message());
        }
        // Trang lỗi mà chưa từng có giá thì chưa có dòng nào, nhưng vẫn phải cho người dùng biết
        found.sources().stream()
                .filter(s -> !READ.contains(s.status()) && !tracked.containsKey(s.source()))
                .forEach(s -> failed.add(s.name()));

        if (group != null) {
            product.setComparedVersion(group.label());
            productRepository.save(product);
        }
        return new ProductScanReport(updated, failed, false,
                updated == 0 ? "Không thấy trang nào đang bán đúng sản phẩm này" : null);
    }

    private void saveOffer(Product product, CompetitorListing listing, Offer offer, boolean firstScan) {
        BigDecimal oldPrice = listing.getLastEffectivePrice();
        listing.setCompetitorName(offer.sourceName());
        listing.setProductUrl(offer.url());
        listing.setSellerName(offer.sellerName());
        listing.setOfferName(offer.name());
        listing.setImageUrl(offer.imageUrl());
        listing.setRating(offer.rating() == null ? null : BigDecimal.valueOf(offer.rating()));
        listing.setReviewCount(offer.reviewCount());
        listing.setSoldCount(offer.soldCount());
        CompetitorListing saved = listingRepository.save(listing);

        boolean discounted = offer.originalPrice() != null;
        PriceResultResponse price = PriceResultResponse.builder()
                .regularPrice(discounted ? offer.originalPrice() : offer.price())
                .salePrice(discounted ? offer.price() : null)
                .effectivePrice(offer.price())
                .inStock(offer.inStock())
                .available(true)
                .productName(offer.name())
                .build();
        // Cào mỗi giờ mà giá đứng yên thì không nhắc lại "đối thủ rẻ hơn"
        boolean priceIsNews = oldPrice == null || oldPrice.compareTo(offer.price()) != 0;
        priceMonitorService.record(saved, product, price, !firstScan && priceIsNews);
    }

    /**
     * Phiên bản đang theo dõi. Nhãn có thể đổi khi trang ghi thêm thông số, lúc đó nhận ra nhóm nhờ các link đã biết.
     *
     * @return null khi không chắc
     */
    static OfferGroup chooseVersion(List<OfferGroup> groups, String label, Set<String> knownUrls) {
        if (label == null) {
            return groups.size() == 1 ? groups.get(0) : null;
        }
        for (OfferGroup group : groups) {
            if (group.label().equals(label)) {
                return group;
            }
        }
        OfferGroup best = null;
        long most = 0;
        boolean tied = false;
        for (OfferGroup group : groups) {
            long known = group.offers().stream().filter(o -> knownUrls.contains(pageOf(o.offer().url()))).count();
            if (known > most) {
                best = group;
                most = known;
                tied = false;
            } else if (known == most) {
                tied = true;
            }
        }
        return tied ? null : best;
    }

    private static boolean alreadySaved(CompetitorListing listing, Instant fetchedAt) {
        return "SUCCESS".equals(listing.getLastCrawlStatus()) && listing.getLastCrawledAt() != null
                && !listing.getLastCrawledAt().isBefore(LocalDateTime.ofInstant(fetchedAt, ZoneId.systemDefault()));
    }

    private void fail(CompetitorListing listing, String status, String error) {
        listing.setLastCrawlStatus(status);
        listing.setLastError(error);
        listingRepository.save(listing);
    }

    private Product requireProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Product not found: " + id));
    }

    /** Bỏ tham số theo dõi và dấu gạch cuối để so hai link cùng một trang. */
    static String pageOf(String url) {
        return url.replaceFirst("^https?://(www\\.)?", "").replaceFirst("[?#].*$", "").replaceFirst("/+$", "");
    }
}
