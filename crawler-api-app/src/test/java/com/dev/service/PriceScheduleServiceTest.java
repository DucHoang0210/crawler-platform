package com.dev.service;

import com.dev.domain.PriceMonitorScheduleMode;
import com.dev.domain.RecurrenceType;
import com.dev.dto.SchedulePriceMonitorRequest;
import org.junit.jupiter.api.Test;
import org.quartz.CronExpression;

import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Date;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PriceScheduleServiceTest {

    private static PriceScheduleService.Recurrence of(RecurrenceType type, Integer hours, Set<DayOfWeek> days, Integer day) {
        return PriceScheduleService.recurrence(new SchedulePriceMonitorRequest(PriceMonitorScheduleMode.RECURRING,
                null, null, null, type, days, day, LocalTime.of(8, 15), hours, null));
    }

    @Test
    void everyFewHoursPassesThroughTheChosenTime() throws Exception {
        CronExpression cron = new CronExpression(of(RecurrenceType.HOURLY, 6, null, null).cron());
        SimpleDateFormat f = new SimpleDateFormat("dd HH:mm");
        Date at = new SimpleDateFormat("yyyy-MM-dd HH:mm").parse("2026-12-23 00:00");
        StringBuilder runs = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            at = cron.getNextValidTimeAfter(at);
            runs.append(f.format(at)).append(", ");
        }
        assertEquals("23 02:15, 23 08:15, 23 14:15, 23 20:15, 24 02:15, ", runs.toString());
    }

    @Test
    void describesEachKind() {
        assertEquals("Mỗi giờ, vào phút 15", of(RecurrenceType.HOURLY, null, null, null).description());
        assertEquals(new PriceScheduleService.Recurrence("0 15 8 * * ?", "Mỗi ngày lúc 08:15"),
                of(RecurrenceType.DAILY, null, null, null));
        assertEquals(new PriceScheduleService.Recurrence("0 15 8 ? * MON,SUN", "Hằng tuần vào T2, CN lúc 08:15"),
                of(RecurrenceType.WEEKLY, null, Set.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY), null));
        assertEquals("0 15 8 31 * ?", of(RecurrenceType.MONTHLY, null, null, 31).cron());
    }

    @Test
    void rejectsIntervalsThatDriftAtMidnight() {
        assertThrows(IllegalArgumentException.class, () -> of(RecurrenceType.HOURLY, 5, null, null));
        assertThrows(IllegalArgumentException.class, () -> of(RecurrenceType.WEEKLY, null, Set.of(), null));
        assertThrows(IllegalArgumentException.class, () -> of(RecurrenceType.MONTHLY, null, null, 32));
    }
}
