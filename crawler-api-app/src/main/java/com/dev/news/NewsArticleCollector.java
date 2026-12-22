package com.dev.news;

import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lấy bài mới của các báo qua RSS, mở từng bài và giữ lại những đoạn có nhắc tới từ khóa.
 */
@Slf4j
@Component
public class NewsArticleCollector {

    static final int MAX_ARTICLES_PER_SITE = 15;
    static final int MAX_CONTENT_CHARS = 3000;
    private static final long DELAY_MS = 500;   // gọi dồn dập thì báo trả 429
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/122.0.0.0 Safari/537.36";

    /** Tên miền -> RSS tin mới. Đã thử từng link ngày 21/12/2026. */
    public static final Map<String, String> FEEDS = Map.of(
            "vnexpress.net", "https://vnexpress.net/rss/tin-moi-nhat.rss",
            "tuoitre.vn", "https://tuoitre.vn/rss/tin-moi-nhat.rss",
            "thanhnien.vn", "https://thanhnien.vn/rss/home.rss",
            "dantri.com.vn", "https://dantri.com.vn/rss/home.rss",
            "vietnamnet.vn", "https://vietnamnet.vn/thoi-su.rss",
            "nld.com.vn", "https://nld.com.vn/rss/home.rss",
            "genk.vn", "https://genk.vn/rss/home.rss",
            "cafef.vn", "https://cafef.vn/home.rss"
    );

    public record Article(String url, String title, String relevantText) {}

    /** Bài mới của một báo có nhắc tới từ khóa. Bài nào lỗi thì bỏ qua bài đó. */
    public List<Article> collect(String domain, String keyword) throws IOException {
        String feed = FEEDS.get(domain);
        if (feed == null) {
            return List.of();
        }

        // link -> tiêu đề; Map để bỏ link trùng
        Map<String, String> links = new LinkedHashMap<>();
        for (Element item : fetch(feed, true).select("item")) {
            String link = item.select("link").text().trim();
            if (!link.isEmpty()) {
                links.putIfAbsent(link, item.select("title").text().trim());
            }
        }

        List<Article> result = new ArrayList<>();
        for (var entry : links.entrySet().stream().limit(MAX_ARTICLES_PER_SITE).toList()) {
            pause();
            try {
                Article article = read(entry.getKey(), entry.getValue(), keyword);
                if (article != null) {
                    result.add(article);
                }
            } catch (IOException e) {
                log.debug("Bỏ qua {}: {}", entry.getKey(), e.getMessage());
            }
        }
        return result;
    }

    Article read(String url, String title, String keyword) throws IOException {
        Document page = fetch(url, false);

        List<String> paragraphs = new ArrayList<>();
        paragraphs.add(page.select("meta[property=og:description]").attr("content"));
        paragraphs.addAll(bodyParagraphs(page));

        String key = normalize(keyword);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < paragraphs.size() && text.length() < MAX_CONTENT_CHARS; i++) {
            // Giữ đoạn có từ khóa cùng một đoạn liền trước và liền sau để AI hiểu ngữ cảnh
            boolean near = false;
            for (int j = Math.max(0, i - 1); j <= Math.min(paragraphs.size() - 1, i + 1); j++) {
                near |= normalize(paragraphs.get(j)).contains(key);
            }
            if (near && !paragraphs.get(i).isBlank()) {
                text.append(paragraphs.get(i)).append('\n');
            }
        }

        if (text.isEmpty() && !normalize(title).contains(key)) {
            return null;
        }
        return new Article(url, title, text.toString().trim());
    }

    /** Thân bài là thẻ chứa nhiều chữ trong các thẻ p con nhất, nên không cần selector riêng cho từng báo. */
    static List<String> bodyParagraphs(Document page) {
        Map<Element, Integer> size = new HashMap<>();
        for (Element p : page.select("p")) {
            if (p.parent() != null) {
                size.merge(p.parent(), p.text().length(), Integer::sum);
            }
        }
        return size.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(body -> body.getKey().children().stream()
                        .filter(e -> e.is("p"))
                        .map(Element::text)
                        .toList())
                .orElse(List.of());
    }

    /** Giữ dấu tiếng Việt; thêm khoảng trắng hai đầu để "vin" không khớp với "vinh". */
    static String normalize(String text) {
        String n = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        return " " + n.replaceAll("[^\\p{L}\\p{N}]+", " ").trim() + " ";
    }

    Document fetch(String url, boolean xml) throws IOException {
        var connection = Jsoup.connect(url).userAgent(USER_AGENT).timeout(10_000);
        if (xml) {
            connection.ignoreContentType(true).parser(Parser.xmlParser());
        }
        return connection.get();
    }

    void pause() {
        try {
            Thread.sleep(DELAY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
