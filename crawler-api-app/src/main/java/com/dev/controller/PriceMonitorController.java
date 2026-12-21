package com.dev.controller;

import com.dev.context.TenantContext;

import com.dev.domain.PriceMonitorScheduleMode;
import com.dev.domain.RecurrenceType;
import com.dev.dto.SchedulePriceMonitorRequest;
import com.dev.domain.PriceSnapshot;
import com.dev.exception.RateLimitExceededException;
import com.dev.repository.PriceSnapshotRepository;

import com.dev.scheduler.PriceMonitorScheduler;

import com.dev.service.PriceMonitorJobExecutor;
import com.dev.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.time.temporal.ChronoUnit;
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

            throw new IllegalArgumentException(
                    "Schedule mode is required"
            );
        }


        String timezone =
                request.timezone() == null
                        ||
                        request.timezone()
                                .isBlank()

                        ? "Asia/Ho_Chi_Minh"

                        : request.timezone();


        ZoneId zoneId =
                ZoneId.of(
                        timezone
                );


        ZonedDateTime now =
                ZonedDateTime.now(
                        zoneId
                );


        // =====================================================
        // RUN NOW
        // =====================================================

        if (
                request.mode()
                        ==
                        PriceMonitorScheduleMode.RUN_NOW
        ) {

            /*
             * Không schedule qua Quartz.
             *
             * Quan trọng:
             * Không xóa recurring schedule đang tồn tại.
             */
            executor.execute(
                    schemaName,
                    listingId
            );


            return ResponseEntity.ok(
                    Map.of(
                            "mode",
                            "RUN_NOW",

                            "executed",
                            true,

                            "listingId",
                            listingId
                    )
            );
        }


        // =====================================================
        // RUN ONCE
        // =====================================================

        if (
                request.mode()
                        ==
                        PriceMonitorScheduleMode.RUN_ONCE
        ) {

            if (
                    request.runAt()
                            == null
            ) {

                throw new IllegalArgumentException(
                        "runAt is required for RUN_ONCE"
                );
            }


            ZonedDateTime runAt =
                    request
                            .runAt()
                            .atZone(
                                    zoneId
                            );


            if (
                    !runAt.isAfter(
                            now
                    )
            ) {

                throw new IllegalArgumentException(
                        "runAt must be in the future"
                );
            }


            scheduler.scheduleOnce(
                    tenantId,
                    schemaName,
                    listingId,
                    runAt
            );


            return ResponseEntity.ok(
                    Map.of(
                            "mode",
                            "RUN_ONCE",

                            "scheduled",
                            true,

                            "listingId",
                            listingId,

                            "runAt",
                            request
                                    .runAt()
                                    .toString(),

                            "timezone",
                            timezone
                    )
            );
        }


        // =====================================================
        // RECURRING
        // =====================================================

        if (
                request.mode()
                        ==
                        PriceMonitorScheduleMode.RECURRING
        ) {

            if (
                    request.startAt()
                            == null
                            ||
                            request.endAt()
                                    == null
            ) {

                throw new IllegalArgumentException(
                        "startAt and endAt are required"
                );
            }


            ZonedDateTime startAt =
                    request
                            .startAt()
                            .atZone(
                                    zoneId
                            );


            ZonedDateTime endAt =
                    request
                            .endAt()
                            .atZone(
                                    zoneId
                            );


            if (
                    startAt.isBefore(
                            // Form chọn giờ theo phút, nên phút hiện tại vẫn hợp lệ
                            now.truncatedTo(ChronoUnit.MINUTES)
                    )
            ) {

                throw new IllegalArgumentException(
                        "startAt must not be in the past"
                );
            }


            if (
                    !endAt.isAfter(
                            startAt
                    )
            ) {

                throw new IllegalArgumentException(
                        "endAt must be after startAt"
                );
            }


            if (
                    request.timeOfDay()
                            == null
            ) {

                throw new IllegalArgumentException(
                        "timeOfDay is required"
                );
            }


            if (
                    request.recurrenceType()
                            == null
            ) {

                throw new IllegalArgumentException(
                        "recurrenceType is required"
                );
            }

            // ===============================================
            // DAILY
            // ===============================================

            if (
                    request.recurrenceType()
                            ==
                            RecurrenceType.DAILY
            ) {

                scheduler.scheduleDaily(
                        tenantId,
                        schemaName,
                        listingId,

                        startAt,
                        endAt,

                        request.timeOfDay(),

                        zoneId
                );
            }

            // ===============================================
            // WEEKLY
            // ===============================================

            if (
                    request.recurrenceType()
                            ==
                            RecurrenceType.WEEKLY
            ) {

                scheduler.scheduleWeekly(
                        tenantId,
                        schemaName,
                        listingId,

                        startAt,
                        endAt,

                        request.daysOfWeek(),

                        request.timeOfDay(),

                        zoneId
                );
            }


            // ===============================================
            // MONTHLY
            // ======================================
            // =========

            else if (
                    request.recurrenceType()
                            ==
                            RecurrenceType.MONTHLY
            ) {

                if (
                        request.dayOfMonth()
                                == null
                ) {

                    throw new IllegalArgumentException(
                            "dayOfMonth is required for MONTHLY schedule"
                    );
                }


                scheduler.scheduleMonthly(
                        tenantId,
                        schemaName,
                        listingId,

                        startAt,
                        endAt,

                        request.dayOfMonth(),

                        request.timeOfDay(),

                        zoneId
                );
            }


            return ResponseEntity.ok(
                    Map.of(
                            "mode",
                            "RECURRING",

                            "recurrenceType",
                            request
                                    .recurrenceType()
                                    .name(),

                            "scheduled",
                            true,

                            "listingId",
                            listingId,

                            "timezone",
                            timezone
                    )
            );
        }


        throw new IllegalArgumentException(
                "Unsupported schedule mode"
        );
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
                scheduler.cancel(
                        tenantId,
                        listingId
                );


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