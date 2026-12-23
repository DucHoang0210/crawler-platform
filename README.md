# Crawler Platform

Nền tảng theo dõi giá đối thủ đa tenant: crawl giá sản phẩm, lưu lịch sử giá, lập lịch crawl bằng Quartz, gửi cảnh báo qua Telegram/ERP webhook.

## Chạy local

Yêu cầu: JDK 17+, Docker.

```bash
docker compose up -d          # Postgres, Redis, MinIO
./gradlew :crawler-api-app:bootRun
```

- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui/index.html
- Chạy không cần MinIO: `MINIO_ENABLED=false ./gradlew :crawler-api-app:bootRun`
- Cấu hình qua biến môi trường, xem `.env.example`.

Crawl trang động (Playwright) cần trình duyệt Chromium; hướng dẫn cài sẽ được bổ sung cùng phần crawl Tiki/TGDĐ.

## Luồng demo (curl)

Chạy nhanh toàn bộ luồng: `scripts/smoke-test.sh` (app phải đang chạy, in `PASS` nếu ổn).

Mọi API sau khi đăng nhập cần header `Authorization: Bearer <token>`; API theo tenant cần thêm `X-Tenant-ID`.

| Bước | API |
|---|---|
| Đăng ký | `POST /api/v1/auth/register` `{username, email, password}` |
| Đăng nhập | `POST /api/v1/auth/login` `{usernameOrEmail, password}` → `token` |
| Tạo tenant | `POST /api/v1/tenants/register` `{companyName}` → `tenantId` |
| Tenant của tôi | `GET /api/v1/tenants/my-tenants` |
| Thêm sản phẩm | `POST /api/v1/products` `{sku, productName, ownPrice}` |
| Quét thử URL bất kỳ | `POST /api/v1/scraper/preview` `{url, platform?}` → tên, giá, còn hàng |
| Thêm link đối thủ | `POST /api/v1/products/{productId}/competitors` `{platform?, competitorName, productUrl, alertThresholdPercent}` (bỏ trống `platform` để tự nhận diện) |
| Crawl ngay | `POST /api/v1/price-monitor/{listingId}/run` → snapshot giá mới nhất |
| Lịch sử giá | `GET /api/v1/price-monitor/{listingId}/history?limit=100` |
| Lập lịch | `POST /api/v1/price-monitor/{listingId}/schedule` |
| Cảnh báo | `GET /api/v1/alerts` |
| Selector theo domain | `GET/PUT /api/v1/domain-configs` `{domain, priceSelector, productNameSelector, dynamic}` |
| Kênh thông báo | `POST /api/v1/webhooks` `{name, type: TELEGRAM or ERP, ...}` (Telegram: gửi thử trước khi lưu), `POST /webhooks/{id}/test`, `DELETE /webhooks/{id}`, `POST /webhooks/telegram/chats` `{token}` để tìm chat ID |

Sàn được hỗ trợ sẵn: `TIKI` (qua API JSON của Tiki), `TGDD` và `DMX` (HTML tĩnh). URL khác dùng `GENERIC`: đọc selector đã cấu hình, rồi JSON-LD / thẻ meta; nếu tải tĩnh không thấy giá thì thử bằng Playwright.

`platform = DEMO` trả về giá giả lập, dùng để kiểm tra luồng khi chưa crawl trang thật.

Lỗi được trả về dạng JSON thống nhất: `{"error": "BAD_REQUEST", "message": "..."}`.
