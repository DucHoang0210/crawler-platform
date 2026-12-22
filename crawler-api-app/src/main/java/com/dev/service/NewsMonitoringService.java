package com.dev.service;

import com.dev.dto.GeminiSentimentResult;
import com.dev.dto.NewsScanResponse;
import com.dev.dto.NewsScanResultItem;
import com.dev.news.NewsArticleCollector;
import com.dev.sentiment.SentimentAnalyzer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Tìm bài báo mới có nhắc tới từ khóa và chấm cảm xúc của từng bài.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NewsMonitoringService {

    /** Mỗi bài tốn một lượt gọi AI; giữ trong hạn mức miễn phí của Gemini. */
    static final int MAX_AI_CALLS = 10;

    private final NewsArticleCollector articleCollector;
    private final SentimentAnalyzer sentimentAnalyzer;

    public NewsScanResponse scanByKeyword(String keywordInput) {
        if (keywordInput == null || keywordInput.isBlank()) {
            throw new IllegalArgumentException("keyword is required.");
        }
        String keyword = keywordInput.trim();

        // Các báo đọc song song; trong một báo thì đọc lần lượt từng bài
        List<NewsArticleCollector.Article> articles = NewsArticleCollector.FEEDS.keySet()
                .parallelStream()
                .flatMap(domain -> collect(domain, keyword).stream())
                .limit(MAX_AI_CALLS)
                .toList();

        List<NewsScanResultItem> matches = new ArrayList<>();
        for (NewsArticleCollector.Article article : articles) {
            matches.add(analyze(keyword, article));
        }

        return NewsScanResponse.builder()
                .keyword(keyword)
                .matchedCount(matches.size())
                .matches(matches)
                .build();
    }

    private NewsScanResultItem analyze(String keyword, NewsArticleCollector.Article article) {
        NewsScanResultItem.NewsScanResultItemBuilder item = NewsScanResultItem.builder()
                .sourceDomain(URI.create(article.url()).getHost())
                .sourceUrl(article.url())
                .title(article.title())
                .description(article.relevantText());
        try {
            GeminiSentimentResult sentiment = sentimentAnalyzer.analyzeSentiment(
                    keyword, article.title(), article.relevantText(), article.url());
            return item.sentimentLabel(sentiment.getLabel())
                    .sentimentScore(sentiment.getScore())
                    .reason(sentiment.getReason())
                    .build();
        } catch (IllegalStateException e) {
            throw e;   // thiếu khóa Gemini: báo lỗi cho cả lần quét
        } catch (RuntimeException e) {
            // Một bài lỗi (ví dụ Gemini trả 429) không làm mất kết quả các bài khác
            log.warn("Không chấm được cảm xúc bài {}: {}", article.url(), e.getMessage());
            return item.sentimentLabel("unknown")
                    .reason("Không phân tích được bài này: " + e.getMessage())
                    .build();
        }
    }

    private List<NewsArticleCollector.Article> collect(String domain, String keyword) {
        try {
            return articleCollector.collect(domain, keyword);
        } catch (Exception e) {
            log.warn("Không đọc được RSS của {}: {}", domain, e.getMessage());
            return List.of();
        }
    }
}
