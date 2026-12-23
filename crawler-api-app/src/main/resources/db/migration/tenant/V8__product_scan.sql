-- ============================================================
-- V8 - So sánh giá theo sản phẩm: một lần cào là hỏi mọi trang bán hàng
-- ============================================================

ALTER TABLE products
    ADD COLUMN auto_scan BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN item_condition VARCHAR(10) NOT NULL DEFAULT 'NEW',
    -- Nhãn phiên bản đang so sánh, ví dụ "256GB · Máy mới"
    ADD COLUMN compared_version VARCHAR(255),
    -- Đổi phiên bản thì biểu đồ chỉ tính từ đây; lịch sử cũ vẫn giữ trong bảng
    ADD COLUMN tracking_since TIMESTAMP,
    ADD COLUMN last_scanned_at TIMESTAMP,
    ADD COLUMN last_scan_message TEXT;

ALTER TABLE competitor_listings
    -- true: do app tự tìm thấy; false: người dùng tự dán URL
    ADD COLUMN auto_tracked BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN offer_name TEXT,
    ADD COLUMN image_url TEXT,
    ADD COLUMN rating NUMERIC(3, 2),
    ADD COLUMN review_count INTEGER,
    ADD COLUMN sold_count INTEGER;

-- Mỗi trang chỉ có một dòng tự tìm cho một sản phẩm
CREATE UNIQUE INDEX uq_competitor_listing_auto
    ON competitor_listings (product_id, platform)
    WHERE auto_tracked;
