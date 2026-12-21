package com.dev.service;

import com.dev.domain.JobConfig;
import com.dev.domain.JobStatus;
import com.dev.repository.JobConfigRepository;
import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.quartz.Scheduler;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JobManagementServiceTest {

    private static final String TENANT = "schema_a";
    private static final String CRON = "0 0/15 * * * ?";

    private final Scheduler scheduler = mock(Scheduler.class);
    private final JobConfigRepository jobs = mock(JobConfigRepository.class);
    private final JobManagementService service = new JobManagementService(scheduler, jobs);

    private JobConfig existing(JobStatus status) {
        JobConfig job = JobConfig.builder().id(1L).tenantId(TENANT).jobName("job").status(status).build();
        when(jobs.findByTenantIdAndJobName(TENANT, "job")).thenReturn(Optional.of(job));
        return job;
    }

    @Test
    void missingJobIsNotFound() {
        assertThrows(NoSuchElementException.class, () -> service.pauseJob(TENANT, "nope"));
        assertThrows(NoSuchElementException.class, () -> service.resumeJob(TENANT, "nope"));
        assertThrows(NoSuchElementException.class, () -> service.deleteJob(TENANT, "nope"));
        assertThrows(NoSuchElementException.class, () -> service.updateCronExpression(TENANT, "nope", CRON));
        verifyNoInteractions(scheduler);
    }

    @Test
    void duplicateNameIsRejected() {
        existing(JobStatus.ACTIVE);

        assertThrows(IllegalArgumentException.class,
                () -> service.scheduleCrawlerJob(TENANT, "job", CRON, "https://a.vn", "h1", ".price"));
        verify(jobs, never()).save(any());
    }

    @Test
    void pauseAndResumeUpdateStatus() throws Exception {
        JobConfig job = existing(JobStatus.ACTIVE);

        service.pauseJob(TENANT, "job");
        assertEquals(JobStatus.PAUSED, job.getStatus());

        service.resumeJob(TENANT, "job");
        assertEquals(JobStatus.ACTIVE, job.getStatus());
    }

    @Test
    void changingCronKeepsPausedJobPaused() throws Exception {
        existing(JobStatus.PAUSED);

        service.updateCronExpression(TENANT, "job", CRON);

        verify(scheduler).rescheduleJob(any(), any());
        verify(scheduler).pauseJob(new JobKey("job", TENANT));
    }
}
