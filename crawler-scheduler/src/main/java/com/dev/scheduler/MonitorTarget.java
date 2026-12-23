package com.dev.scheduler;

/** Thứ được đặt lịch cào: một sản phẩm (mọi trang) hoặc một link riêng lẻ. */
public record MonitorTarget(Type type, Long id) {

    public enum Type {
        PRODUCT("product-scan"),
        /** Giữ nguyên tên cũ để các lịch đã lưu trong QRTZ_* vẫn tìm thấy. */
        LISTING("price-monitor");

        final String group;

        Type(String group) {
            this.group = group;
        }
    }

    public static MonitorTarget product(Long id) {
        return new MonitorTarget(Type.PRODUCT, id);
    }

    public static MonitorTarget listing(Long id) {
        return new MonitorTarget(Type.LISTING, id);
    }
}
