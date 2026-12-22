-- Kết quả tìm kiếm cho người mua và danh mục sản phẩm của các trang, dùng chung cho mọi tenant.
CREATE TABLE IF NOT EXISTS public.shopping_cache (
    cache_key  VARCHAR(500) PRIMARY KEY,
    payload    TEXT         NOT NULL,
    fetched_at TIMESTAMPTZ  NOT NULL
);
