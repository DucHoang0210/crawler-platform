package com.dev.news;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NewsArticleCollectorTest {

    private static final String RSS = """
            <rss><channel>
              <item><title>Vinfast ra mắt xe mới</title><link>https://vnexpress.net/a.html</link></item>
              <item><title>Bài trùng</title><link>https://vnexpress.net/a.html</link></item>
              <item><title>Thời tiết Hà Nội</title><link>https://vnexpress.net/b.html</link></item>
              <item><title>Lỗi</title><link>https://vnexpress.net/broken.html</link></item>
            </channel></rss>""";

    private static final String ARTICLE_A = """
            <html><head><meta property="og:description" content="Mẫu xe điện mới được giới thiệu sáng nay."></head>
            <body>
              <nav><p>Trang chủ</p></nav>
              <article>
                <p>Đoạn mở đầu không liên quan, nói về thị trường chung.</p>
                <p>Đoạn này dài hơn để làm ngữ cảnh trước.</p>
                <p>Vinfast cho biết đơn đặt hàng tăng mạnh trong tháng.</p>
                <p>Đoạn sau giải thích lý do.</p>
                <p>Đoạn cuối không cần gửi cho AI vì ở quá xa từ khóa.</p>
              </article>
              <footer><p>Bản quyền</p></footer>
            </body></html>""";

    private static final String ARTICLE_B = """
            <html><body><article>
              <p>Hà Nội có mưa rào. Ông Vinh ở phố Huế cho biết trời lạnh.</p>
              <p>Nhiệt độ thấp nhất 15 độ.</p>
            </article></body></html>""";

    /** Bản không gọi mạng: trả trang có sẵn theo link. */
    private final NewsArticleCollector collector = new NewsArticleCollector() {
        private final Map<String, String> pages = Map.of(
                "https://vnexpress.net/rss/tin-moi-nhat.rss", RSS,
                "https://vnexpress.net/a.html", ARTICLE_A,
                "https://vnexpress.net/b.html", ARTICLE_B);

        @Override
        Document fetch(String url, boolean xml) throws IOException {
            String html = pages.get(url);
            if (html == null) throw new IOException("404 " + url);
            return xml ? Jsoup.parse(html, "", Parser.xmlParser()) : Jsoup.parse(html, url);
        }

        @Override
        void pause() {
        }
    };

    @Test
    void keepsOnlyParagraphsAroundTheKeyword() throws IOException {
        List<NewsArticleCollector.Article> articles = collector.collect("vnexpress.net", "vinfast");

        assertEquals(1, articles.size(), "bài trùng chỉ đọc một lần, bài lỗi bị bỏ qua");
        NewsArticleCollector.Article a = articles.get(0);
        assertEquals("Vinfast ra mắt xe mới", a.title());
        assertEquals("""
                Đoạn này dài hơn để làm ngữ cảnh trước.
                Vinfast cho biết đơn đặt hàng tăng mạnh trong tháng.
                Đoạn sau giải thích lý do.""", a.relevantText());
    }

    @Test
    void wholeWordsOnly() throws IOException {
        // "Vinh" không được khớp với từ khóa "vin"
        assertTrue(collector.collect("vnexpress.net", "vin").isEmpty());
        assertEquals(1, collector.collect("vnexpress.net", "Hà Nội").size());
    }

    @Test
    void unknownSiteGivesNothing() throws IOException {
        assertTrue(collector.collect("example.com", "vinfast").isEmpty());
    }
}
