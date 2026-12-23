package com.dev.scheduler;

public interface ProductScanJobHandler {

    void executeProduct(String schemaName, Long productId);
}
