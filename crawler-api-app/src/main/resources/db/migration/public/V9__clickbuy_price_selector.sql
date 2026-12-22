-- Clickbuy: giá trong JSON-LD có lúc khác giá đang bán nên phải đọc giá hiện trên trang.
-- Các trang khác trong mục Mua hàng tự đọc được giá, không cần cấu hình.
INSERT INTO public.crawler_domain_config (domain, is_dynamic, timeout_ms, price_selector, product_name_selector)
VALUES ('clickbuy.com.vn', FALSE, 5000, '[data-cb-price]', 'h1')
ON CONFLICT (domain) DO NOTHING;
