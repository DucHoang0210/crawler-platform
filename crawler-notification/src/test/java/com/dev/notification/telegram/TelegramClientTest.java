package com.dev.notification.telegram;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TelegramClientTest {

    private static final String TOKEN = "123456789:AAEabcdefghijklmnopqrstuvwxyz012345";

    private HttpServer server;
    private TelegramClient client;
    private String requestPath;
    private String requestBody;
    private int status = 200;
    private String response = "{\"ok\":true,\"result\":{}}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            requestPath = exchange.getRequestURI().getPath();
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = clientFor("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static TelegramClient clientFor(String url) {
        return new TelegramClient(WebClient.builder(), url, Duration.ofSeconds(3));
    }

    @Test
    void sendsMessageWithTrimmedTokenAndChatId() {
        client.sendMessage(" " + TOKEN + "\n", " -100123 ", "Xin chào");
        assertEquals("/bot" + TOKEN + "/sendMessage", requestPath);
        assertTrue(requestBody.contains("\"chat_id\":\"-100123\""));
        assertTrue(requestBody.contains("Xin chào"));
    }

    @Test
    void rejectsAutofilledAccountInsteadOfCallingTelegram() {
        assertThrows(IllegalArgumentException.class, () -> client.sendMessage(TOKEN, "hoang@example.com", "x"));
        assertThrows(IllegalArgumentException.class, () -> client.sendMessage("MatKhau@123", "123", "x"));
        assertThrows(IllegalArgumentException.class, () -> client.sendMessage(null, null, "x"));
        assertNull(requestPath);
    }

    @Test
    void explainsTelegramErrors() {
        assertTrue(errorFor(401, "Unauthorized").contains("bot token"));
        assertTrue(errorFor(400, "Bad Request: chat not found").contains("Start"));
        assertTrue(errorFor(403, "Forbidden: bot was blocked by the user").contains("không được phép"));
        assertTrue(errorFor(400, "Bad Request: message is too long").contains("message is too long"));
    }

    private String errorFor(int code, String description) {
        status = code;
        response = "{\"ok\":false,\"error_code\":" + code + ",\"description\":\"" + description + "\"}";
        String message = assertThrows(IllegalStateException.class,
                () -> client.sendMessage(TOKEN, "1", "x")).getMessage();
        assertFalse(message.contains(TOKEN));
        return message;
    }

    @Test
    void connectionFailureDoesNotLeakToken() {
        TelegramClient offline = clientFor("http://localhost:1");
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> offline.sendMessage(TOKEN, "1", "x"));
        assertTrue(e.getMessage().contains("không kết nối được Telegram"));
        assertFalse(e.getMessage().contains(TOKEN));
        assertNull(e.getCause());
    }

    @Test
    void findsEachChatOnceNewestFirst() {
        response = """
                {"ok":true,"result":[
                 {"update_id":1,"message":{"chat":{"id":42,"type":"private","first_name":"Đức","last_name":"Hoàng"}}},
                 {"update_id":2,"my_chat_member":{"chat":{"id":-1009,"type":"supergroup","title":"Nhóm bán hàng"}}},
                 {"update_id":3,"message":{"chat":{"id":-1009,"type":"supergroup","title":"Nhóm bán hàng"}}},
                 {"update_id":4,"poll":{"id":"7"}}]}
                """;
        assertEquals(List.of(
                new TelegramClient.Chat("-1009", "Nhóm bán hàng", "supergroup"),
                new TelegramClient.Chat("42", "Đức Hoàng", "private")
        ), client.findChats(TOKEN));
        assertEquals("/bot" + TOKEN + "/getUpdates", requestPath);
    }
}
