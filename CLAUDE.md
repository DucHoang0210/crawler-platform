# CLAUDE.md

Spring Boot 3.2 / Java 17 multi-module (Gradle). Theo dõi giá đối thủ đa tenant. Chủ dự án nói tiếng Việt.
Frontend nằm ở repo riêng (`crawler-web`), không thêm frontend vào repo này.

## Modules
- `crawler-api-app`: app chạy duy nhất (controller, service, Flyway migrations, `GlobalExceptionHandler`).
- `crawler-core`: entity, repository, DTO dùng chung. Không có servlet/security ở đây.
- `crawler-multitenancy`: `TenantContext`, `TenantInterceptor` (đọc `X-Tenant-ID`), `TenantExecutionService` (chạy code trong schema tenant).
- `crawler-scraper`: `PriceScraper` theo platform (`TIKI`, `TGDD`/`DMX`, ...), chọn qua `PriceScraperRegistry`; `PlatformDetector` đoán platform từ URL; fallback `GenericSelectorPriceScraper` đọc selector từ bảng `public.crawler_domain_config`. `DynamicScraper` dùng Playwright.
- `crawler-scheduler`: Quartz (job store JDBC, bảng `QRTZ_*`). `crawler-notification`: outbox + sender TELEGRAM/ERP. `crawler-storage`: MinIO lưu evidence HTML. `crawler-ai`: Gemini sentiment.

## Đa tenant
- Mỗi tenant một schema `schema_<tên>`; bảng dùng chung nằm ở `public`.
- Migration: `db/migration/public` (chạy lúc khởi động) và `db/migration/tenant` (chạy cho từng schema tenant qua `DynamicFlywayService`). Thêm bảng tenant thì thêm file ở `tenant/`, đừng sửa file cũ.
- Code chạy ngoài HTTP request (job, listener) phải bọc trong `TenantExecutionService.execute(schema, ...)`.

## Build và chạy
- `docker compose up -d` (Postgres, Redis, MinIO), rồi `./gradlew :crawler-api-app:bootRun`. Không có MinIO: `MINIO_ENABLED=false`.
- Maven Central trả 429 khi tải song song: thêm `--max-workers=1`.
- Swagger: `/swagger-ui/index.html`. Kiểm tra luồng demo: `scripts/smoke-test.sh` (cần app đang chạy).
- Test: `./gradlew test`.

## Quy ước
- Lỗi: ném `IllegalArgumentException` (400), `EntityNotFoundException`/`NoSuchElementException` (404), `IllegalStateException` (422); handler trả `{error, message}`.
- Tiki và TGDĐ chặn IP nước ngoài/datacenter: test crawl thật trên máy ở Việt Nam. Logic parse có unit test với fixture.
- `platform = DEMO` cho giá giả lập khi không cần crawl thật.
- File dùng LF. Commit message tiếng Anh, kiểu `fix: ...`, `feat: ...`.
