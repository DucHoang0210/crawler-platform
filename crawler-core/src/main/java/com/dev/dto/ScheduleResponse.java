package com.dev.dto;

import java.time.Instant;

/**
 * Lịch cào của một sản phẩm.
 *
 * @param description      ví dụ "Mỗi ngày lúc 08:00", null khi chưa có lịch
 * @param listingSchedules số lịch kiểu cũ đang đặt riêng cho từng link của sản phẩm
 */
public record ScheduleResponse(boolean scheduled, String description, Instant nextRunAt, int listingSchedules) {
}
