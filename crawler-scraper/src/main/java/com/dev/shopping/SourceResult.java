package com.dev.shopping;

import java.util.List;

/** @param unavailable số sản phẩm đúng yêu cầu nhưng trang đã ngừng bán hoặc không còn giá */
public record SourceResult(List<Offer> offers, int unavailable) {
}
