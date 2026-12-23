package com.dev.notification.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Gọi Telegram Bot API. Bot token nằm trong URL nên mọi lỗi đều được viết lại,
 * không để thông báo gốc (có kèm URL) lọt ra log, alert_outbox.last_error hay API.
 */
@Component
@Slf4j
public class TelegramClient {

    private static final Pattern TOKEN = Pattern.compile("\\d+:[A-Za-z0-9_-]{20,}");
    private static final Pattern CHAT_ID = Pattern.compile("-?\\d+|@[A-Za-z][A-Za-z0-9_]{3,}");
    private static final List<String> CHAT_SOURCES =
            List.of("message", "edited_message", "channel_post", "edited_channel_post", "my_chat_member");

    private final WebClient.Builder webClientBuilder;
    private final String apiUrl;
    private final Duration timeout;

    public TelegramClient(
            WebClient.Builder webClientBuilder,
            @Value("${crawler.telegram.api-url:https://api.telegram.org}") String apiUrl,
            @Value("${crawler.telegram.timeout:10s}") Duration timeout
    ) {
        this.webClientBuilder = webClientBuilder;
        this.apiUrl = apiUrl;
        this.timeout = timeout;
    }

    /** Cuộc trò chuyện bot nhìn thấy gần đây, để người dùng chọn thay vì tự tìm chat ID. */
    public record Chat(String id, String name, String type) {
    }

    public void sendMessage(String token, String chatId, String text) {
        call(checkToken(token), "sendMessage", Map.of(
                "chat_id", checkChatId(chatId),
                "text", text,
                "disable_web_page_preview", true
        ));
    }

    /** Các cuộc trò chuyện đã nhắn cho bot (Telegram chỉ giữ trong 24 giờ), mới nhất ở trên. */
    public List<Chat> findChats(String token) {
        JsonNode updates = call(checkToken(token), "getUpdates", Map.of("timeout", 0));
        Map<String, Chat> chats = new LinkedHashMap<>();
        for (JsonNode update : updates) {
            for (String source : CHAT_SOURCES) {
                JsonNode chat = update.path(source).path("chat");
                if (chat.hasNonNull("id")) {
                    String id = chat.get("id").asText();
                    chats.remove(id);
                    chats.put(id, new Chat(id, chatName(chat), chat.path("type").asText()));
                }
            }
        }
        List<Chat> result = new ArrayList<>(chats.values());
        Collections.reverse(result);
        return result;
    }

    public static String checkToken(String token) {
        String value = token == null ? "" : token.trim();
        if (!TOKEN.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Bot token không đúng dạng. Token do @BotFather cấp có dạng 123456789:AAE...");
        }
        return value;
    }

    public static String checkChatId(String chatId) {
        String value = chatId == null ? "" : chatId.trim();
        if (!CHAT_ID.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Chat ID phải là một dãy số (nhóm có dấu trừ ở đầu) hoặc @tên_kênh");
        }
        return value;
    }

    private JsonNode call(String token, String method, Map<String, Object> body) {
        JsonNode response;
        try {
            response = webClientBuilder.build()
                    .post()
                    .uri(apiUrl + "/bot" + token + "/" + method)
                    .bodyValue(body)
                    // Telegram trả JSON {ok, error_code, description} cả khi lỗi, nên đọc body ở mọi mã trạng thái
                    .exchangeToMono(r -> r.bodyToMono(JsonNode.class))
                    .timeout(timeout)
                    .onErrorResume(e -> {
                        log.warn("Telegram {} failed: {}", method, e.getClass().getSimpleName());
                        return Mono.empty();
                    })
                    .block();
        } catch (RuntimeException e) {
            log.warn("Telegram {} failed: {}", method, e.getClass().getSimpleName());
            response = null;
        }
        if (response == null) {
            throw new IllegalStateException(
                    "Máy chạy backend không kết nối được Telegram. Kiểm tra mạng, một số nhà mạng ở Việt Nam chặn Telegram.");
        }
        if (!response.path("ok").asBoolean()) {
            throw new IllegalStateException(explain(response));
        }
        return response.path("result");
    }

    static String explain(JsonNode error) {
        String description = error.path("description").asText("");
        String lower = description.toLowerCase(Locale.ROOT);
        if (error.path("parameters").hasNonNull("migrate_to_chat_id")) {
            return "Nhóm Telegram đã đổi chat ID thành "
                    + error.path("parameters").get("migrate_to_chat_id").asText() + ". Hãy thêm lại kênh với chat ID này.";
        }
        if (lower.contains("chat not found")) {
            return "Telegram không tìm thấy chat ID này. Hãy mở bot, bấm Start (hoặc thêm bot vào nhóm) rồi thử lại.";
        }
        return switch (error.path("error_code").asInt()) {
            case 401, 404 -> "Telegram không nhận bot token này. Hãy chép lại token từ @BotFather.";
            case 403 -> "Bot không được phép nhắn vào đây. Hãy bấm Start với bot hoặc thêm bot vào nhóm.";
            case 409 -> "Bot này đang được một ứng dụng khác dùng để nhận tin, nên không tìm được chat ID. Hãy nhập chat ID bằng tay.";
            case 429 -> "Telegram đang giới hạn số tin gửi. Hãy thử lại sau ít phút.";
            default -> "Telegram báo lỗi: " + (description.isBlank() ? "không rõ" : description);
        };
    }

    private static String chatName(JsonNode chat) {
        if (chat.hasNonNull("title")) {
            return chat.get("title").asText();
        }
        String name = (chat.path("first_name").asText("") + " " + chat.path("last_name").asText("")).trim();
        return name.isEmpty() ? chat.path("username").asText(chat.get("id").asText()) : name;
    }
}
