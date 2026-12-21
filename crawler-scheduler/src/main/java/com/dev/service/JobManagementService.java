package com.dev.service;

import com.dev.domain.JobConfig;
import com.dev.domain.JobStatus;
import com.dev.job.DynamicCrawlerJob;
import com.dev.repository.JobConfigRepository;
import lombok.RequiredArgsConstructor;
import org.quartz.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class JobManagementService {

    private final Scheduler scheduler;
    private final JobConfigRepository jobConfigRepository;

    @Transactional
    public void scheduleCrawlerJob(String tenantId, String jobName, String cronExpression, String url, String titleSelector, String priceSelector) {
        try {
            if (!CronExpression.isValidExpression(cronExpression)) {
                throw new IllegalArgumentException("Invalid cron expression: " + cronExpression);
            }

            if (jobConfigRepository.findByTenantIdAndJobName(tenantId, jobName).isPresent()) {
                throw new IllegalArgumentException("Job already exists: " + jobName);
            }

            JobConfig jobConfig = JobConfig.builder()
                    .tenantId(tenantId)
                    .jobName(jobName)
                    .targetUrl(url)
                    .cronExpression(cronExpression)
                    .cssSelector(titleSelector)
                    .xpathExpression(priceSelector)
                    .status(JobStatus.ACTIVE)
                    .updatedAt(LocalDateTime.now())
                    .createdAt(LocalDateTime.now())
                    .build();
            jobConfig = jobConfigRepository.save(jobConfig);

            JobKey jobKey = new JobKey(jobName, tenantId);
            JobDetail jobDetail = JobBuilder.newJob(DynamicCrawlerJob.class)
                    .withIdentity(jobKey)
                    .usingJobData("tenantId", tenantId)
                    .usingJobData("jobConfigId", jobConfig.getId())
                    .storeDurably()
                    .build();

            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity(jobName + "_trigger", tenantId)
                    .withSchedule(CronScheduleBuilder.cronSchedule(cronExpression))
                    .build();

            scheduler.scheduleJob(jobDetail, trigger);
        } catch (SchedulerException e) {
            throw new RuntimeException("Failed to schedule Quartz Job", e);
        }
    }

    @Transactional
    public void updateCronExpression(String tenantId, String jobName, String newCronExpression) throws SchedulerException {
        if (!CronExpression.isValidExpression(newCronExpression)) {
            throw new IllegalArgumentException("Invalid cron expression: " + newCronExpression);
        }

        JobConfig jobConfig = requireJob(tenantId, jobName);
        TriggerKey triggerKey = new TriggerKey(jobName + "_trigger", tenantId);
        jobConfig.setCronExpression(newCronExpression);
        jobConfigRepository.save(jobConfig);

        Trigger newTrigger = TriggerBuilder.newTrigger()
                .withIdentity(triggerKey)
                .forJob(new JobKey(jobName, tenantId))
                .withSchedule(CronScheduleBuilder.cronSchedule(newCronExpression))
                .build();

        scheduler.rescheduleJob(triggerKey, newTrigger);

        // Trigger mới luôn ở trạng thái chạy, nên job đang tạm dừng phải được dừng lại
        if (jobConfig.getStatus() == JobStatus.PAUSED) {
            scheduler.pauseJob(new JobKey(jobName, tenantId));
        }
    }

    @Transactional
    public void pauseJob(String tenantId, String jobName) throws SchedulerException {
        JobConfig jobConfig = requireJob(tenantId, jobName);
        jobConfig.setStatus(JobStatus.PAUSED);
        jobConfigRepository.save(jobConfig);
        scheduler.pauseJob(new JobKey(jobName, tenantId));
    }

    @Transactional
    public void resumeJob(String tenantId, String jobName) throws SchedulerException {
        JobConfig jobConfig = requireJob(tenantId, jobName);
        jobConfig.setStatus(JobStatus.ACTIVE);
        jobConfigRepository.save(jobConfig);
        scheduler.resumeJob(new JobKey(jobName, tenantId));
    }

    @Transactional
    public void deleteJob(String tenantId, String jobName) throws SchedulerException {
        JobConfig jobConfig = requireJob(tenantId, jobName);
        scheduler.deleteJob(new JobKey(jobName, tenantId));
        jobConfigRepository.delete(jobConfig);
    }

    private JobConfig requireJob(String tenantId, String jobName) {
        return jobConfigRepository.findByTenantIdAndJobName(tenantId, jobName)
                .orElseThrow(() -> new NoSuchElementException("Job not found: " + jobName));
    }
}