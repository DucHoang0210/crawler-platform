package com.dev.dto;

import java.util.List;

/**
 * Kết quả một lần cào sản phẩm trên mọi trang.
 *
 * @param updated       số nơi bán đọc được giá
 * @param failed        tên các nơi không đọc được giá lần này
 * @param chooseVersion true khi có nhiều phiên bản và người dùng phải chọn một để so sánh
 * @param message       điều người dùng cần biết, null nếu ổn
 */
public record ProductScanReport(int updated, List<String> failed, boolean chooseVersion, String message) {
}
