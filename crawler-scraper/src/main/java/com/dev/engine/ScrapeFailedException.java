package com.dev.engine;

/**
 * Không tải được trang của đối thủ (sai địa chỉ, bị chặn, quá thời gian...).
 */
public class ScrapeFailedException extends RuntimeException {

    public ScrapeFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
