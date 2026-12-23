# CLAUDE.md

Spring Boot 3.2 / Java 17 multi-module (Gradle). Theo dõi giá đối thủ đa tenant. Chủ dự án nói tiếng Việt.
Frontend nằm ở repo riêng (`crawler-web`), không thêm frontend vào repo này.

## Modules
- `crawler-api-app`: app chạy duy nhất (controller, service, Flyway migrations, `GlobalExceptionHandler`).
- `crawler-core`: entity, repository, DTO dùng chung. Không có servlet/security ở đây.
- `crawler-multitenancy`: `TenantContext`, `TenantInterceptor` (đọc `X-Tenant-ID`), `TenantExecutionService` (chạy code trong schema tenant).
- `crawler-scraper`: `PriceScraper` theo platform (`TIKI`, `TGDD`/`DMX`, ...), chọn qua `PriceScraperRegistry`; `PlatformDetector` đoán platform từ URL; fallback `GenericSelectorPriceScraper` đọc selector từ bảng `public.crawler_domain_config`. `DynamicScraper` dùng Playwright.
- Tìm hàng cho người mua (`com.dev.shopping` trong `crawler-scraper`, `GET /api/v1/shopping/search`, không cần `X-Tenant-ID`): `ProductSpec` đọc tên sản phẩm, `ProductMatcher` quyết định có đúng sản phẩm không, `OfferComparer` gom theo phiên bản và chọn nơi mua. Kết quả tìm lưu ở Redis 30 phút và ở `public.shopping_cache` lâu dài; Redis tắt thì tự dùng PostgreSQL (`RedisFallback`). Thêm trang mới: nếu giá trong JSON-LD đúng với giá hiện trên trang thì thêm một `Shop` vào `JsonLdShops`, không thì viết bean `ShoppingSource` riêng. `GET /api/v1/shopping/sources` trả danh sách trang cho Mua hàng, Quét URL và Cài đặt; frontend không ghi cứng tên trang. Sửa cách ghép thì thêm tên thật vào `ProductMatcherTest` và tăng `CACHE_VERSION` trong `ShoppingSearchService`.
- So sánh giá theo sản phẩm (`ProductScanService`, `/api/v1/products/{id}/scan|schedule|price-history`): một lần cào tìm sản phẩm trên mọi `ShoppingSource` theo tên, mỗi trang lưu một `CompetitorListing` có `autoTracked = true`, rồi cào cả link người dùng tự dán. Chỉ so trong một phiên bản (`products.compared_version`); có nhiều phiên bản mà chưa chọn thì không lưu gì. Lịch đặt cho cả sản phẩm (`MonitorTarget.product`), lịch theo từng link là kiểu cũ.
- `crawler-scheduler`: Quartz (job store JDBC, bảng `QRTZ_*`). `crawler-notification`: outbox + sender TELEGRAM/ERP. `crawler-storage`: MinIO lưu evidence HTML. `crawler-ai`: Gemini sentiment.
- `ml/`: code Python để chủ dự án tự train mô hình tích cực/tiêu cực (TF-IDF, PhoBERT), xem `ml/README.md`. Chủ dự án tự chạy train và tự gán nhãn; dữ liệu, mô hình và `.venv` không commit.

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
- Gọi trang bán hàng bằng User-Agent khai đúng là bot: Tiki trả 403 cho User-Agent giả trình duyệt. robots.txt của CellphoneS cấm trang tìm kiếm, nên tìm qua sitemap (90 MB, lưu ở `public.shopping_cache`, tải lại mỗi tuần). FPT Shop cũng cấm trang tìm kiếm nên dùng sitemap ngành hàng.
- Hoàng Hà Mobile, Clickbuy, Điện Thoại Hay (dienthoaihay.vn): tìm qua sitemap (`SitemapShoppingSource`). Clickbuy: JSON-LD có lúc sai giá nên đọc giá hiện trên trang; tồn kho cửa hàng nằm ở địa chỉ bị robots.txt cấm (`/*?`), đừng gọi. Điện Thoại Hay ghi máy "siêu lướt", đã kích hoạt là hàng mới; ta xếp vào máy cũ.
- Phong Vũ, GearVN, HACOM, ThinkPro, Di Động Việt, Viettel Store, MediaMart, XTmobile: tìm qua sitemap, khai báo trong `JsonLdShops`. HACOM trả 403 cho User-Agent giả trình duyệt, nên `StaticScraper` khai đúng là bot với mọi trang có trong Mua hàng.
- TGDĐ và ĐMX: giá JSON-LD có lúc sai nên đọc giá hiện trên trang trước (`MwgShownPrice`). TGDĐ yêu cầu cách 5 giây giữa hai lần gọi (`crawler.shopping.tgdd-delay-ms`).
- Lazada và TikTok Shop trả về bước xác minh chống bot: không cào, không tìm cách lách. Muốn có thì dùng API chính thức của sàn.
- Tiki và TGDĐ chặn IP nước ngoài/datacenter: test crawl thật trên máy ở Việt Nam. Logic parse có unit test với fixture.
- Telegram: gọi qua `TelegramClient` (token nằm trong URL nên lỗi phải viết lại, không log lỗi gốc). Thử không cần Telegram thật: đặt `CRAWLER_TELEGRAM_API_URL` tới server giả.
- `platform = DEMO` cho giá giả lập khi không cần crawl thật.
- File dùng LF. Commit message tiếng Anh, kiểu `fix: ...`, `feat: ...`.
