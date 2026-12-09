CREATE TABLE IF NOT EXISTS public.crawler_domain_config (
                                                            id BIGSERIAL PRIMARY KEY,
                                                            domain VARCHAR(255) NOT NULL UNIQUE,
    is_dynamic BOOLEAN NOT NULL DEFAULT FALSE,
    timeout_ms INTEGER DEFAULT 5000
    );