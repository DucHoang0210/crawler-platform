package com.dev.notification.sender;

import com.dev.domain.WebhookConfig;
import com.dev.dto.PriceAlertEvent;
import com.dev.notification.AlertSender;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class TelegramAlertSender
        implements AlertSender {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final WebClient.Builder webClientBuilder;

    @Override
    public boolean supports(String type) {
        return "TELEGRAM".equalsIgnoreCase(type);
    }

    @Override
    public void send(
            WebhookConfig config,
            PriceAlertEvent event
    ) {

        validateConfig(config);

        String telegramUrl =
                "https://api.telegram.org/bot"
                        + config.getSecretKey()
                        + "/sendMessage";

        webClientBuilder
                .build()
                .post()
                .uri(telegramUrl)
                .bodyValue(
                        Map.of(
                                "chat_id", config.getDestination(),
                                "text", buildMessage(event),
                                "disable_web_page_preview", true
                        )
                )
                .retrieve()
                .toBodilessEntity()
                .block();
    }

    /**
     * Tin nhắn dạng văn bản thuần (không dùng parse_mode) để không phải escape ký tự đặc biệt
     * trong tên sản phẩm hay URL.
     */
    static String buildMessage(PriceAlertEvent event) {

        String type = event.resolvedAlertType();
        StringBuilder sb = new StringBuilder();

        sb.append(switch (type) {
            case "PRICE_INCREASE" -> "📈 ĐỐI THỦ TĂNG GIÁ";
            case "UNDERCUT_OWN_PRICE" -> "⚠️ ĐỐI THỦ RẺ HƠN BẠN";
            case "OUT_OF_STOCK" -> "📦 ĐỐI THỦ HẾT HÀNG";
            case "BACK_IN_STOCK" -> "🔁 ĐỐI THỦ CÓ HÀNG TRỞ LẠI";
            default -> "🚨 ĐỐI THỦ GIẢM GIÁ";
        }).append("\n\n");

        if (event.getProductName() != null) {
            sb.append("Sản phẩm: ").append(event.getProductName());
            if (event.getProductSku() != null) {
                sb.append(" (").append(event.getProductSku()).append(")");
            }
            sb.append("\n");
        }

        sb.append("Đối thủ: ").append(nullToDash(event.getCompetitorName()))
                .append(" · ").append(nullToDash(event.getPlatform())).append("\n");

        switch (type) {
            case "PRICE_DROP", "PRICE_INCREASE" -> {
                sb.append("Giá đối thủ: ").append(money(event.getOldPrice()))
                        .append(" → ").append(money(event.getNewPrice()))
                        .append(" (").append("PRICE_DROP".equals(type) ? "-" : "+")
                        .append(percent(changePercent(event))).append(")\n");
            }
            case "UNDERCUT_OWN_PRICE" -> {
                sb.append("Giá đối thủ: ").append(money(event.getNewPrice())).append("\n");
                sb.append("Rẻ hơn bạn: ").append(percent(changePercent(event))).append("\n");
            }
            default -> sb.append("Giá đối thủ: ").append(money(event.getNewPrice())).append("\n");
        }

        if (event.getOwnPrice() != null) {
            sb.append("Giá của bạn: ").append(money(event.getOwnPrice())).append("\n");
        }

        if (event.getThresholdPercent() != null && event.getThresholdPercent().signum() > 0
                && !type.endsWith("STOCK")) {
            sb.append("Ngưỡng cảnh báo: ").append(percent(event.getThresholdPercent())).append("\n");
        }

        if (event.getObservedAt() != null) {
            sb.append("Thời điểm: ").append(event.getObservedAt().format(TIME_FORMAT)).append("\n");
        }

        if (event.getProductUrl() != null) {
            sb.append("\n").append(event.getProductUrl());
        }

        return sb.toString().trim();
    }

    private static BigDecimal changePercent(PriceAlertEvent event) {
        return event.getChangePercent() != null ? event.getChangePercent() : event.getDropPercent();
    }

    private static String money(BigDecimal value) {
        if (value == null) {
            return "-";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0", symbols).format(value.setScale(0, RoundingMode.HALF_UP)) + "₫";
    }

    private static String percent(BigDecimal value) {
        if (value == null) {
            return "-";
        }
        return value.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private void validateConfig(
            WebhookConfig config
    ) {

        if (config.getSecretKey() == null
                || config.getSecretKey().isBlank()) {
            throw new IllegalArgumentException(
                    "Telegram bot token is required"
            );
        }

        if (config.getDestination() == null
                || config.getDestination().isBlank()) {
            throw new IllegalArgumentException(
                    "Telegram chat id is required"
            );
        }
    }
}
