-- ============================================================
-- V7 - Hỗ trợ cảnh báo nhiều loại + cooldown
-- alert_type giờ có thể là: PRICE_DROP, PRICE_INCREASE, UNDERCUT_OWN_PRICE,
-- OUT_OF_STOCK, BACK_IN_STOCK.
-- Index phục vụ truy vấn cooldown: đã có cảnh báo cùng loại cho listing gần đây chưa.
-- ============================================================

CREATE INDEX IF NOT EXISTS idx_price_alert_listing_type_time
    ON price_alerts (
                     competitor_listing_id,
                     alert_type,
                     detected_at DESC
        );
