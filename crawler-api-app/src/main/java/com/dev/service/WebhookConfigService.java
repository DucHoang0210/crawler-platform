package com.dev.service;

import com.dev.domain.WebhookConfig;
import com.dev.dto.WebhookConfigRequest;
import com.dev.notification.telegram.TelegramClient;
import com.dev.repository.WebhookConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class WebhookConfigService {

    /** Khớp với các AlertSender hiện có (TelegramAlertSender, ErpWebhookSender). */
    public static final List<String> SUPPORTED_TYPES = List.of("TELEGRAM", "ERP");

    private static final String TELEGRAM = "TELEGRAM";

    private final WebhookConfigRepository repository;

    private final TelegramClient telegramClient;

    public WebhookConfig create(
            WebhookConfigRequest request
    ) {

        if (request.getType() == null
                || request.getType().isBlank()) {
            throw new IllegalArgumentException(
                    "Webhook type is required"
            );
        }

        String type = request.getType().trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_TYPES.contains(type)) {
            throw new IllegalArgumentException(
                    "Unsupported webhook type: " + type + ". Supported: " + SUPPORTED_TYPES
            );
        }

        String secretKey = request.getSecretKey();
        String destination = request.getDestination();
        if (TELEGRAM.equals(type)) {
            secretKey = TelegramClient.checkToken(secretKey);
            destination = TelegramClient.checkChatId(destination);
            // Gửi thử trước khi lưu: sai token hay chat ID thì báo ngay, không đợi đến lúc có cảnh báo thật.
            telegramClient.sendMessage(secretKey, destination,
                    "✅ Đã kết nối CrawlerPrice (" + request.getName() + "). Cảnh báo giá sẽ được gửi vào đây.");
        }

        WebhookConfig config =
                WebhookConfig.builder()

                        .name(
                                request.getName()
                        )

                        .type(
                                type
                        )

                        .targetUrl(
                                request.getTargetUrl()
                        )

                        .secretKey(
                                secretKey
                        )

                        .destination(
                                destination
                        )

                        .isActive(true)

                        .build();

        return repository.save(config);
    }

    public List<WebhookConfig> getAll() {
        return repository.findAll();
    }

    public WebhookConfig getById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy kênh nhận cảnh báo"));
    }

    public void sendTest(WebhookConfig config) {
        if (!TELEGRAM.equals(config.getType())) {
            throw new IllegalArgumentException("Chỉ gửi thử được với kênh Telegram");
        }
        telegramClient.sendMessage(config.getSecretKey(), config.getDestination(),
                "🔔 Tin thử từ CrawlerPrice (" + config.getName() + "). Kênh này đang nhận cảnh báo.");
    }

    public void delete(Long id) {
        repository.delete(getById(id));
    }
}
