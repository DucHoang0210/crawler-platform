package com.dev.service;

import com.dev.context.TenantContext;
import com.dev.domain.CompetitorListing;
import com.dev.domain.PriceAlert;
import com.dev.domain.PriceSnapshot;
import com.dev.domain.Product;
import com.dev.dto.PriceAlertEvent;
import com.dev.dto.PriceResultResponse;
import com.dev.engine.PriceScraper;
import com.dev.engine.PriceScraperRegistry;
import com.dev.event.PriceSnapshotEvidenceEvent;
import com.dev.notification.AlertPublisher;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.PriceAlertRepository;
import com.dev.repository.PriceSnapshotRepository;
import com.dev.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PriceMonitorService {

    public static final String PRICE_DROP = "PRICE_DROP";
    public static final String PRICE_INCREASE = "PRICE_INCREASE";
    public static final String UNDERCUT_OWN_PRICE = "UNDERCUT_OWN_PRICE";
    public static final String OUT_OF_STOCK = "OUT_OF_STOCK";
    public static final String BACK_IN_STOCK = "BACK_IN_STOCK";

    private static final BigDecimal DEFAULT_THRESHOLD = BigDecimal.valueOf(5);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final CompetitorListingRepository competitorListingRepository;

    private final PriceSnapshotRepository priceSnapshotRepository;

    private final PriceAlertRepository priceAlertRepository;

    private final ProductRepository productRepository;

    private final PriceScraperRegistry scraperRegistry;

    private final AlertPublisher alertPublisher;

    private final ApplicationEventPublisher eventPublisher;

    /**
     * Không gửi lại cùng một loại cảnh báo cho cùng listing trong khoảng thời gian này,
     * tránh spam Telegram khi giá dao động liên tục.
     */
    @Value("${crawler.alert.cooldown-hours:6}")
    private long alertCooldownHours;

    @Transactional
    public void monitor(Long listingId) {

        // =========================================
        // 1. Tìm listing
        // =========================================

        CompetitorListing listing = competitorListingRepository
                .findById(listingId)
                .orElseThrow(() -> new java.util.NoSuchElementException(
                        "Competitor listing not found: " + listingId
                ));

        if (Boolean.FALSE.equals(listing.getActive())) {
            return;
        }

        // =========================================
        // 2. Chọn scraper (fallback: GenericSelectorPriceScraper)
        // =========================================

        PriceScraper scraper = scraperRegistry.getScraper(listing.getPlatform(), listing.getProductUrl());

        // =========================================
        // 3. Crawl
        // =========================================

        PriceResultResponse result;

        try {
            result = scraper.fetchPrice(listing.getProductUrl());
        } catch (Exception e) {
            markFailed(listing, e.getMessage());
            throw e;
        }

        if (result == null
                || !result.available()
                || result.effectivePrice() == null) {
            markFailed(listing, "Price is unavailable");
            return;
        }

        Product product = productRepository.findById(listing.getProductId()).orElse(null);
        record(listing, product, result, true);
    }

    /**
     * Lưu một giá vừa đọc được và tạo cảnh báo nếu cần.
     *
     * @param undercutAlert false thì không báo "đối thủ rẻ hơn giá của mình" cho lần đọc này
     */
    @Transactional
    public void record(CompetitorListing listing, Product product, PriceResultResponse result, boolean undercutAlert) {

        // =========================================
        // 4. Trạng thái trước khi cập nhật
        // =========================================

        BigDecimal oldPrice = listing.getLastEffectivePrice();
        Boolean oldInStock = listing.getLastInStock();
        BigDecimal newPrice = result.effectivePrice();
        LocalDateTime now = LocalDateTime.now();

        // =========================================
        // 5. Lưu lịch sử giá
        // =========================================

        PriceSnapshot snapshot = priceSnapshotRepository.save(
                PriceSnapshot.builder()
                        .competitorListingId(listing.getId())
                        .regularPrice(result.regularPrice())
                        .salePrice(result.salePrice())
                        .effectivePrice(newPrice)
                        .discountPercent(calculateDiscountPercent(result.regularPrice(), newPrice))
                        .inStock(result.inStock())
                        .promotionText(result.promotionText())
                        .crawledAt(now)
                        .build()
        );

        publishEvidenceEvent(listing, snapshot, result);

        // =========================================
        // 6. Update trạng thái listing
        // =========================================

        listing.setLastRegularPrice(result.regularPrice());
        listing.setLastSalePrice(result.salePrice());
        listing.setLastEffectivePrice(newPrice);
        listing.setLastInStock(result.inStock());
        listing.setLastCrawledAt(now);
        listing.setLastCrawlStatus("SUCCESS");
        listing.setLastError(null);
        competitorListingRepository.save(listing);

        // =========================================
        // 7. Đánh giá các điều kiện cảnh báo
        // =========================================

        BigDecimal threshold = listing.getAlertThresholdPercent() != null
                ? listing.getAlertThresholdPercent()
                : DEFAULT_THRESHOLD;

        BigDecimal ownPrice = product != null ? product.getOwnPrice() : null;

        List<AlertCandidate> candidates = new ArrayList<>();

        // 7.1 Biến động so với lần crawl trước (bỏ qua lần crawl đầu tiên)
        if (oldPrice != null) {
            BigDecimal drop = percentBelow(oldPrice, newPrice);
            if (drop.compareTo(threshold) >= 0) {
                candidates.add(new AlertCandidate(PRICE_DROP, oldPrice, newPrice, drop));
            }

            BigDecimal rise = percentAbove(oldPrice, newPrice);
            if (rise.compareTo(threshold) >= 0) {
                candidates.add(new AlertCandidate(PRICE_INCREASE, oldPrice, newPrice, rise));
            }
        }

        // 7.2 Đối thủ rẻ hơn giá của mình vượt ngưỡng
        BigDecimal undercut = percentBelow(ownPrice, newPrice);
        if (undercutAlert && ownPrice != null && undercut.compareTo(threshold) >= 0) {
            candidates.add(new AlertCandidate(UNDERCUT_OWN_PRICE, ownPrice, newPrice, undercut));
        }

        // 7.3 Thay đổi tồn kho
        if (Boolean.TRUE.equals(oldInStock) && Boolean.FALSE.equals(result.inStock())) {
            candidates.add(new AlertCandidate(OUT_OF_STOCK, newPrice, newPrice, BigDecimal.ZERO));
        } else if (Boolean.FALSE.equals(oldInStock) && Boolean.TRUE.equals(result.inStock())) {
            candidates.add(new AlertCandidate(BACK_IN_STOCK, newPrice, newPrice, BigDecimal.ZERO));
        }

        // =========================================
        // 8. Tạo PriceAlert + publish vào alert_outbox
        // =========================================

        LocalDateTime cooldownStart = now.minusHours(alertCooldownHours);

        for (AlertCandidate candidate : candidates) {

            if (priceAlertRepository.existsByCompetitorListingIdAndAlertTypeAndDetectedAtAfter(
                    listing.getId(), candidate.type(), cooldownStart)) {
                log.info("Skip alert {} for listing {}: still in {}h cooldown",
                        candidate.type(), listing.getId(), alertCooldownHours);
                continue;
            }

            PriceAlert alert = priceAlertRepository.save(
                    PriceAlert.builder()
                            .competitorListingId(listing.getId())
                            .priceSnapshotId(snapshot.getId())
                            .alertType(candidate.type())
                            .oldPrice(candidate.referencePrice())
                            .newPrice(candidate.newPrice())
                            .changePercent(candidate.changePercent())
                            .thresholdPercent(threshold)
                            .status("PENDING")
                            .detectedAt(now)
                            .build()
            );

            alertPublisher.publish(
                    PriceAlertEvent.builder()
                            .alertId(alert.getId())
                            .alertType(candidate.type())
                            .competitorListingId(listing.getId())
                            .platform(listing.getPlatform())
                            .competitorName(listing.getCompetitorName())
                            .productUrl(listing.getProductUrl())
                            .productSku(product != null ? product.getSku() : null)
                            .productName(product != null ? product.getProductName() : null)
                            .ownPrice(ownPrice)
                            .oldPrice(candidate.referencePrice())
                            .newPrice(candidate.newPrice())
                            .changePercent(candidate.changePercent())
                            .dropPercent(candidate.changePercent())
                            .thresholdPercent(threshold)
                            .observedAt(now)
                            .build()
            );
        }
    }

    /**
     * referencePrice: giá dùng để so sánh (giá cũ của đối thủ, hoặc giá của mình với UNDERCUT_OWN_PRICE).
     */
    private record AlertCandidate(
            String type,
            BigDecimal referencePrice,
            BigDecimal newPrice,
            BigDecimal changePercent
    ) {
    }

    private void markFailed(CompetitorListing listing, String error) {
        listing.setLastCrawlStatus("FAILED");
        listing.setLastError(error);
        listing.setLastCrawledAt(LocalDateTime.now());
        competitorListingRepository.save(listing);
    }

    // =====================================================
    // CRAWL EVIDENCE Publisher
    // =====================================================

    private void publishEvidenceEvent(
            CompetitorListing listing,
            PriceSnapshot snapshot,
            PriceResultResponse result
    ) {

        if (result == null
                || result.evidence() == null
                || !result.evidence().hasContent()) {

            log.debug("No crawl evidence available. listingId={}, snapshotId={}",
                    listing.getId(), snapshot.getId());
            return;
        }

        String schemaName = TenantContext.getCurrentTenant();

        if (schemaName == null || schemaName.isBlank()) {
            log.warn("Cannot publish crawl evidence because tenant schema is missing. listingId={}, snapshotId={}",
                    listing.getId(), snapshot.getId());
            return;
        }

        eventPublisher.publishEvent(
                new PriceSnapshotEvidenceEvent(
                        schemaName,
                        snapshot.getId(),
                        listing.getId(),
                        result.evidence().rawPayload(),
                        result.evidence().contentType()
                )
        );

        log.debug("Crawl evidence event published. schema={}, listingId={}, snapshotId={}",
                schemaName, listing.getId(), snapshot.getId());
    }

    // =====================================================
    // PERCENT HELPERS
    // =====================================================

    /**
     * Phần trăm mà {@code price} thấp hơn {@code reference}, tính trên {@code reference}.
     * Trả về 0 nếu thiếu dữ liệu hoặc price không thấp hơn.
     * Ví dụ: reference=100, price=90 → 10.
     */
    static BigDecimal percentBelow(BigDecimal reference, BigDecimal price) {

        if (reference == null
                || price == null
                || reference.signum() <= 0
                || price.compareTo(reference) >= 0) {
            return BigDecimal.ZERO;
        }

        return reference
                .subtract(price)
                .multiply(HUNDRED)
                .divide(reference, 4, RoundingMode.HALF_UP);
    }

    /**
     * Phần trăm mà {@code price} cao hơn {@code reference}, tính trên {@code reference}.
     * Ví dụ: reference=100, price=110 → 10.
     */
    static BigDecimal percentAbove(BigDecimal reference, BigDecimal price) {

        if (reference == null
                || price == null
                || reference.signum() <= 0
                || price.compareTo(reference) <= 0) {
            return BigDecimal.ZERO;
        }

        return price
                .subtract(reference)
                .multiply(HUNDRED)
                .divide(reference, 4, RoundingMode.HALF_UP);
    }

    private BigDecimal calculateDiscountPercent(
            BigDecimal regularPrice,
            BigDecimal effectivePrice
    ) {
        return percentBelow(regularPrice, effectivePrice);
    }
}
