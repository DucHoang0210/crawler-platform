package com.dev.shopping;

/** Một trang bán hàng có thể tìm sản phẩm. Thêm trang mới bằng cách thêm một bean cài interface này. */
public interface ShoppingSource {

    String code();

    String displayName();

    /** Tên miền không có "www.", dùng chung cho mục cài đặt selector. */
    String domain();

    /** Trả về các nơi bán khớp với yêu cầu, đúng tình trạng mới/cũ cần tìm. */
    SourceResult search(ProductSpec query, ItemCondition condition);
}
