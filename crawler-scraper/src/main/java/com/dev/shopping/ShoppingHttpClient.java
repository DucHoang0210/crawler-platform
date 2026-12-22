package com.dev.shopping;

import com.dev.engine.ScrapeFailedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.zip.GZIPInputStream;

/**
 * Gọi trang bán hàng với User-Agent khai đúng là bot. Trang nào từ chối thì báo lỗi, không tìm cách lách.
 */
@Component
public class ShoppingHttpClient {

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final String userAgent;

    public ShoppingHttpClient(@Value("${crawler.shopping.user-agent:PriceCompareBot/1.0}") String userAgent) {
        this.userAgent = userAgent;
    }

    public String get(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", userAgent)
                .header("Accept-Language", "vi-VN,vi;q=0.9")
                .header("Accept-Encoding", "gzip")
                .build();
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 404 || response.statusCode() == 410) {
                throw new PageGoneException(url);
            }
            if (response.statusCode() != 200) {
                throw new ScrapeFailedException(request.uri().getHost() + " trả về mã " + response.statusCode(), null);
            }
            byte[] body = response.body();
            if ("gzip".equalsIgnoreCase(response.headers().firstValue("Content-Encoding").orElse(""))) {
                try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
                    body = in.readAllBytes();
                }
            }
            return new String(body, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ScrapeFailedException("Không kết nối được " + request.uri().getHost(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScrapeFailedException("Bị ngắt khi gọi " + request.uri().getHost(), e);
        }
    }
}
