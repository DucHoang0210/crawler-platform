package com.dev.shopping;

/** Trang đang được chuẩn bị dữ liệu lần đầu, thử lại sau ít phút là có. */
public class SourcePreparingException extends RuntimeException {
    public SourcePreparingException(String message) {
        super(message);
    }
}
