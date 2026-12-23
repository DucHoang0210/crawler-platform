package com.dev.job;

import com.dev.scheduler.ProductScanJobHandler;
import lombok.RequiredArgsConstructor;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;

/** Cào một sản phẩm trên mọi trang bán hàng. */
@DisallowConcurrentExecution
@RequiredArgsConstructor
public class ProductScanJob implements Job {

    private final ProductScanJobHandler handler;

    @Override
    public void execute(JobExecutionContext context) {
        JobDataMap data = context.getMergedJobDataMap();
        handler.executeProduct(data.getString("schemaName"), data.getLong("productId"));
    }
}
