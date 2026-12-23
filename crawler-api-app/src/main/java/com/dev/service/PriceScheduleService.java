package com.dev.service;

import com.dev.dto.SchedulePriceMonitorRequest;
import com.dev.domain.PriceMonitorScheduleMode;
import com.dev.scheduler.MonitorTarget;
import com.dev.scheduler.PriceMonitorScheduler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.stream.Collectors;

/** Đổi yêu cầu đặt lịch của người dùng thành lịch Quartz. */
@Service
@RequiredArgsConstructor
public class PriceScheduleService {

    /** Chỉ nhận số giờ chia hết 24, nếu không khoảng cách giữa hai lần chạy sẽ lệch lúc qua ngày. */
    private static final Set<Integer> INTERVALS = Set.of(1, 2, 3, 4, 6, 8, 12);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_HOUR = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final PriceMonitorScheduler scheduler;

    record Recurrence(String cron, String description) {
    }

    /** Đặt lịch RUN_ONCE hoặc RECURRING; trả về múi giờ đã dùng. */
    public String schedule(String tenantId, String schemaName, MonitorTarget target, SchedulePriceMonitorRequest request) {
        String timezone = request.timezone() == null || request.timezone().isBlank()
                ? "Asia/Ho_Chi_Minh" : request.timezone();
        ZoneId zone = ZoneId.of(timezone);
        ZonedDateTime now = ZonedDateTime.now(zone);

        if (request.mode() == PriceMonitorScheduleMode.RUN_ONCE) {
            if (request.runAt() == null) {
                throw new IllegalArgumentException("runAt is required for RUN_ONCE");
            }
            ZonedDateTime runAt = request.runAt().atZone(zone);
            if (!runAt.isAfter(now)) {
                throw new IllegalArgumentException("runAt must be in the future");
            }
            scheduler.scheduleOnce(tenantId, schemaName, target, runAt, "Một lần lúc " + DATE_HOUR.format(runAt));
            return timezone;
        }
        if (request.mode() != PriceMonitorScheduleMode.RECURRING) {
            throw new IllegalArgumentException("Unsupported schedule mode");
        }

        if (request.startAt() == null || request.endAt() == null) {
            throw new IllegalArgumentException("startAt and endAt are required");
        }
        ZonedDateTime startAt = request.startAt().atZone(zone);
        ZonedDateTime endAt = request.endAt().atZone(zone);
        // Form chọn giờ theo phút, nên phút hiện tại vẫn hợp lệ
        if (startAt.isBefore(now.truncatedTo(ChronoUnit.MINUTES))) {
            throw new IllegalArgumentException("startAt must not be in the past");
        }
        if (!endAt.isAfter(startAt)) {
            throw new IllegalArgumentException("endAt must be after startAt");
        }
        Recurrence recurrence = recurrence(request);
        scheduler.scheduleCron(tenantId, schemaName, target, startAt, endAt, recurrence.cron(), zone,
                recurrence.description() + ", đến " + DATE_HOUR.format(endAt));
        return timezone;
    }

    static Recurrence recurrence(SchedulePriceMonitorRequest request) {
        LocalTime time = request.timeOfDay();
        if (time == null) {
            throw new IllegalArgumentException("timeOfDay is required");
        }
        if (request.recurrenceType() == null) {
            throw new IllegalArgumentException("recurrenceType is required");
        }
        String at = " lúc " + HOUR.format(time);
        String clock = time.getSecond() + " " + time.getMinute() + " ";
        return switch (request.recurrenceType()) {
            case HOURLY -> {
                int every = request.intervalHours() == null ? 1 : request.intervalHours();
                if (!INTERVALS.contains(every)) {
                    throw new IllegalArgumentException("intervalHours must be 1, 2, 3, 4, 6, 8 or 12");
                }
                yield new Recurrence(clock + time.getHour() % every + "/" + every + " * * ?",
                        every == 1 ? "Mỗi giờ, vào phút " + time.getMinute()
                                : "Mỗi " + every + " giờ, tính từ " + HOUR.format(time));
            }
            case DAILY -> new Recurrence(clock + time.getHour() + " * * ?", "Mỗi ngày" + at);
            case WEEKLY -> {
                if (request.daysOfWeek() == null || request.daysOfWeek().isEmpty()) {
                    throw new IllegalArgumentException("daysOfWeek is required for WEEKLY schedule");
                }
                String days = request.daysOfWeek().stream().sorted()
                        .map(d -> d.name().substring(0, 3)).collect(Collectors.joining(","));
                String names = request.daysOfWeek().stream().sorted()
                        .map(d -> d == DayOfWeek.SUNDAY ? "CN" : "T" + (d.getValue() + 1)).collect(Collectors.joining(", "));
                yield new Recurrence(clock + time.getHour() + " ? * " + days, "Hằng tuần vào " + names + at);
            }
            case MONTHLY -> {
                Integer day = request.dayOfMonth();
                if (day == null || day < 1 || day > 31) {
                    throw new IllegalArgumentException("dayOfMonth must be between 1 and 31");
                }
                yield new Recurrence(clock + time.getHour() + " " + day + " * ?", "Ngày " + day + " hằng tháng" + at);
            }
        };
    }
}
