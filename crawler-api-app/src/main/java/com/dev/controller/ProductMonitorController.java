package com.dev.controller;

import com.dev.context.TenantContext;
import com.dev.domain.CompetitorListing;
import com.dev.dto.PricePoint;
import com.dev.dto.ProductScanReport;
import com.dev.dto.SchedulePriceMonitorRequest;
import com.dev.dto.ScheduleResponse;
import com.dev.exception.RateLimitExceededException;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.PriceSnapshotRepository;
import com.dev.repository.ProductRepository;
import com.dev.scheduler.MonitorTarget;
import com.dev.scheduler.PriceMonitorScheduler;
import com.dev.scheduler.PriceMonitorScheduler.Planned;
import com.dev.service.PriceScheduleService;
import com.dev.service.ProductScanService;
import com.dev.service.RateLimitService;
import com.dev.service.TenantExecutionService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;

/** Cào và đặt lịch cho cả sản phẩm: một lần là mọi trang bán hàng cùng các link đã dán. */
@RestController
@RequestMapping("/api/v1/products/{productId}")
@RequiredArgsConstructor
public class ProductMonitorController {

    private static final int SCANS_PER_MINUTE = 10;

    private final ProductScanService productScanService;
    private final PriceScheduleService priceScheduleService;
    private final PriceMonitorScheduler scheduler;
    private final RateLimitService rateLimitService;
    private final TenantExecutionService tenantExecutionService;
    private final ProductRepository productRepository;
    private final CompetitorListingRepository listingRepository;
    private final PriceSnapshotRepository snapshotRepository;

    @Operation(summary = "Cào giá sản phẩm trên mọi trang ngay bây giờ")
    @PostMapping("/scan")
    public ProductScanReport scan(@PathVariable Long productId, @RequestAttribute("currentUserId") Long userId) {
        if (!rateLimitService.allow("product-scan:" + userId, SCANS_PER_MINUTE, Duration.ofMinutes(1))) {
            throw new RateLimitExceededException("Bạn cào hơi nhanh, hãy thử lại sau một phút");
        }
        return productScanService.scan(TenantContext.getCurrentTenant(), productId);
    }

    @Operation(summary = "Lịch sử giá của mọi nơi bán, cho biểu đồ")
    @GetMapping("/price-history")
    public List<PricePoint> history(@PathVariable Long productId, @RequestParam(defaultValue = "30") int days) {
        LocalDateTime since = LocalDateTime.now().minusDays(Math.min(Math.max(days, 1), 366));
        return tenantExecutionService.execute(TenantContext.getCurrentTenant(),
                () -> snapshotRepository.findPoints(productId, since));
    }

    @GetMapping("/schedule")
    public ScheduleResponse schedule(@PathVariable Long productId, @RequestAttribute("tenantId") String tenantId) {
        Planned planned = scheduler.find(tenantId, MonitorTarget.product(productId)).orElse(null);
        int perLink = (int) listingIds(productId).stream()
                .filter(id -> scheduler.find(tenantId, MonitorTarget.listing(id)).isPresent()).count();
        return new ScheduleResponse(planned != null, planned == null ? null : planned.description(),
                planned == null ? null : planned.nextRunAt(), perLink);
    }

    /** Lịch của sản phẩm thay cho các lịch đặt riêng từng link trước đây, nếu không mỗi link bị cào hai lần. */
    @PostMapping("/schedule")
    public ScheduleResponse setSchedule(@PathVariable Long productId, @RequestAttribute("tenantId") String tenantId,
                                        @RequestBody SchedulePriceMonitorRequest request) {
        List<Long> listings = listingIds(productId);
        priceScheduleService.schedule(tenantId, TenantContext.getCurrentTenant(), MonitorTarget.product(productId), request);
        listings.forEach(id -> scheduler.cancel(tenantId, MonitorTarget.listing(id)));
        return schedule(productId, tenantId);
    }

    @DeleteMapping("/schedule")
    public ScheduleResponse cancelSchedule(@PathVariable Long productId, @RequestAttribute("tenantId") String tenantId) {
        scheduler.cancel(tenantId, MonitorTarget.product(productId));
        listingIds(productId).forEach(id -> scheduler.cancel(tenantId, MonitorTarget.listing(id)));
        return schedule(productId, tenantId);
    }

    private List<Long> listingIds(Long productId) {
        return tenantExecutionService.execute(TenantContext.getCurrentTenant(), () -> {
            if (!productRepository.existsById(productId)) {
                throw new NoSuchElementException("Product not found: " + productId);
            }
            return listingRepository.findByProductId(productId).stream().map(CompetitorListing::getId).toList();
        });
    }
}
