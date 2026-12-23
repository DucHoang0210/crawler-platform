package com.dev.controller;

import com.dev.context.TenantContext;

import com.dev.domain.PriceMonitorScheduleMode;
import com.dev.dto.SchedulePriceMonitorRequest;
import com.dev.domain.PriceSnapshot;
import com.dev.exception.RateLimitExceededException;
import com.dev.repository.PriceSnapshotRepository;

import com.dev.scheduler.MonitorTarget;
import com.dev.scheduler.PriceMonitorScheduler;

import com.dev.service.PriceMonitorJobExecutor;
import com.dev.service.PriceScheduleService;
import com.dev.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;


@RestController
@RequestMapping(
        "/api/v1/price-monitor"
)
@RequiredArgsConstructor
public class PriceMonitorController {

    private final PriceMonitorJobExecutor
            executor;

    private final PriceMonitorScheduler
            scheduler;

    private final PriceScheduleService priceScheduleService;

    private final RateLimitService rateLimitService;

    private final PriceSnapshotRepository priceSnapshotRepository;

    // =========================================================
    // MANUAL RUN
    // =========================================================

    @PostMapping("/{listingId}/run")
    public ResponseEntity<?> run(
            @PathVariable Long listingId,
            HttpServletRequest request
    ) {

        Long userId = (Long) request.getAttribute("currentUserId");


        if (userId == null) {

            throw new IllegalStateException(
                    "Current user id is missing"
            );
        }


        String key =
                "crawler:local:rate:price-monitor:"
                        + userId;


        boolean allowed =
                rateLimitService.allow(
                        key,
                        10,
                        Duration.ofMinutes(1)
                );


        if (!allowed) {

            throw new RateLimitExceededException(
                    "Price monitor request limit exceeded"
            );
        }


        String schemaName =
                TenantContext.getCurrentTenant();


        executor.execute(
                schemaName,
                listingId
        );

        // Trả về snapshot mới nhất để frontend hiển thị giá vừa cào được
        List<PriceSnapshot> snapshots =
                priceSnapshotRepository
                        .findByCompetitorListingIdOrderByCrawledAtDesc(listingId);

        if (snapshots.isEmpty()) {
            return ResponseEntity.accepted()
                    .body(Map.of("listingId", listingId, "status", "NO_SNAPSHOT"));
        }

        return ResponseEntity.ok(snapshots.get(0));
    }


    // =========================================================
    // PRICE HISTORY (cho biểu đồ lịch sử giá)
    // =========================================================

    @GetMapping("/{listingId}/history")
    public ResponseEntity<List<PriceSnapshot>> history(
            @PathVariable Long listingId,
            @RequestParam(defaultValue = "100") int limit
    ) {
        List<PriceSnapshot> snapshots =
                priceSnapshotRepository
                        .findByCompetitorListingIdOrderByCrawledAtDesc(listingId);

        return ResponseEntity.ok(
                snapshots.subList(0, Math.min(Math.max(limit, 1), snapshots.size()))
        );
    }


    // =========================================================
    // ADVANCED SCHEDULER
    // =========================================================

    @PostMapping(
            "/{listingId}/schedule"
    )
    public ResponseEntity<
            Map<String, Object>
            > schedule(
            @PathVariable
            Long listingId,

            @RequestBody
            SchedulePriceMonitorRequest request,

            HttpServletRequest servletRequest
    ) {

        String tenantId =
                requireTenantId(
                        servletRequest
                );


        String schemaName =
                requireSchema();


        if (request.mode() == null) {
            throw new IllegalArgumentException("Schedule mode is required");
        }

        if (request.mode() == PriceMonitorScheduleMode.RUN_NOW) {
            // Chạy ngay, không đụng tới lịch đang có
            executor.execute(schemaName, listingId);
            return ResponseEntity.ok(Map.of("mode", "RUN_NOW", "executed", true, "listingId", listingId));
        }

        String timezone = priceScheduleService.schedule(
                tenantId, schemaName, MonitorTarget.listing(listingId), request);

        return ResponseEntity.ok(Map.of(
                "mode", request.mode().name(),
                "scheduled", true,
                "listingId", listingId,
                "timezone", timezone
        ));
    }


    // =========================================================
    // CANCEL PLANNED SCHEDULE
    // =========================================================

    @DeleteMapping(
            "/{listingId}/schedule"
    )
    public ResponseEntity<
            Map<String, Object>
            > cancel(
            @PathVariable
            Long listingId,

            HttpServletRequest request
    ) {

        String tenantId =
                requireTenantId(
                        request
                );


        boolean cancelled =
                scheduler.cancel(tenantId, MonitorTarget.listing(listingId));


        return ResponseEntity.ok(
                Map.of(
                        "listingId",
                        listingId,

                        "cancelled",
                        cancelled
                )
        );
    }


    // =========================================================
    // HELPERS
    // =========================================================

    private String requireSchema() {

        String schema =
                TenantContext
                        .getCurrentTenant();


        if (
                schema == null
                        ||
                        schema.isBlank()
        ) {

            throw new IllegalStateException(
                    "Tenant schema is not available"
            );
        }


        return schema;
    }


    private String requireTenantId(
            HttpServletRequest request
    ) {

        Object value =
                request.getAttribute(
                        "tenantId"
                );


        if (
                !(value instanceof String tenantId)
                        ||
                        tenantId.isBlank()
        ) {

            throw new IllegalStateException(
                    "Tenant ID is not available"
            );
        }


        return tenantId;
    }
}