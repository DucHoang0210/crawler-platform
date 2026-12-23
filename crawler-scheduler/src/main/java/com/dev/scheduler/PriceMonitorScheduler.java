package com.dev.scheduler;

import com.dev.job.PriceMonitorJob;
import com.dev.job.ProductScanJob;
import lombok.RequiredArgsConstructor;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.ScheduleBuilder;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.SimpleScheduleBuilder;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Optional;
import java.util.TimeZone;

/** Mỗi sản phẩm hoặc link chỉ có một lịch; đặt lịch mới sẽ thay lịch cũ. */
@Service
@RequiredArgsConstructor
public class PriceMonitorScheduler {

    private final Scheduler scheduler;

    public record Planned(String description, Instant nextRunAt) {
    }

    public void scheduleOnce(String tenantId, String schemaName, MonitorTarget target,
                             ZonedDateTime runAt, String description) {
        replace(tenantId, schemaName, target, description, runAt, null,
                SimpleScheduleBuilder.simpleSchedule().withRepeatCount(0).withMisfireHandlingInstructionFireNow());
    }

    public void scheduleCron(String tenantId, String schemaName, MonitorTarget target,
                             ZonedDateTime startAt, ZonedDateTime endAt,
                             String cronExpression, ZoneId zoneId, String description) {
        replace(tenantId, schemaName, target, description, startAt, endAt,
                CronScheduleBuilder.cronSchedule(cronExpression)
                        .inTimeZone(TimeZone.getTimeZone(zoneId))
                        // Server tắt đúng giờ chạy thì khi bật lại không chạy bù hàng loạt
                        .withMisfireHandlingInstructionDoNothing());
    }

    public boolean cancel(String tenantId, MonitorTarget target) {
        try {
            return scheduler.deleteJob(jobKey(tenantId, target));
        } catch (SchedulerException e) {
            throw new IllegalStateException("Failed to cancel price monitor schedule", e);
        }
    }

    public Optional<Planned> find(String tenantId, MonitorTarget target) {
        try {
            Trigger trigger = scheduler.getTrigger(triggerKey(tenantId, target));
            return Optional.ofNullable(trigger)
                    .filter(t -> t.getNextFireTime() != null)
                    .map(t -> new Planned(t.getDescription(), t.getNextFireTime().toInstant()));
        } catch (SchedulerException e) {
            throw new IllegalStateException("Failed to read price monitor schedule", e);
        }
    }

    private void replace(String tenantId, String schemaName, MonitorTarget target, String description,
                         ZonedDateTime startAt, ZonedDateTime endAt, ScheduleBuilder<?> schedule) {
        boolean product = target.type() == MonitorTarget.Type.PRODUCT;
        JobKey jobKey = jobKey(tenantId, target);
        JobDetail job = JobBuilder.newJob(product ? ProductScanJob.class : PriceMonitorJob.class)
                .withIdentity(jobKey)
                .usingJobData("tenantId", tenantId)
                .usingJobData("schemaName", schemaName)
                .usingJobData(product ? "productId" : "listingId", target.id())
                .build();
        Trigger trigger = TriggerBuilder.newTrigger()
                .withIdentity(triggerKey(tenantId, target))
                .withDescription(description)
                .forJob(job)
                .startAt(Date.from(startAt.toInstant()))
                .endAt(endAt == null ? null : Date.from(endAt.toInstant()))
                .withSchedule(schedule)
                .build();
        if (trigger.getFireTimeAfter(null) == null) {
            // Báo trước khi xóa lịch cũ, nếu không người dùng mất cả hai
            throw new IllegalArgumentException("Không có lần chạy nào giữa thời điểm bắt đầu và kết thúc");
        }
        try {
            scheduler.deleteJob(jobKey);
            scheduler.scheduleJob(job, trigger);
        } catch (SchedulerException e) {
            throw new IllegalStateException("Failed to schedule price monitor", e);
        }
    }

    private static JobKey jobKey(String tenantId, MonitorTarget target) {
        String group = target.type().group;
        return JobKey.jobKey(group + "-" + tenantId + "-" + target.id(), group);
    }

    private static TriggerKey triggerKey(String tenantId, MonitorTarget target) {
        String group = target.type().group;
        return TriggerKey.triggerKey(group + "-trigger-" + tenantId + "-" + target.id(), group);
    }
}
