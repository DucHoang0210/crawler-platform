package com.dev.service;

import com.dev.dto.GeminiSentimentResult;
import com.dev.dto.NewsScanResponse;
import com.dev.news.NewsArticleCollector;
import com.dev.news.NewsArticleCollector.Article;
import com.dev.sentiment.SentimentAnalyzer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NewsMonitoringServiceTest {

    private final NewsArticleCollector collector = mock(NewsArticleCollector.class);
    private final SentimentAnalyzer analyzer = mock(SentimentAnalyzer.class);
    private final NewsMonitoringService service = new NewsMonitoringService(collector, analyzer);

    @Test
    void oneFailedArticleDoesNotLoseTheOthers() throws Exception {
        when(collector.collect(anyString(), anyString())).thenReturn(List.of());
        when(collector.collect(eq("tuoitre.vn"), anyString())).thenReturn(List.of(
                new Article("https://tuoitre.vn/1.htm", "Tin tốt", "đoạn 1"),
                new Article("https://tuoitre.vn/2.htm", "Tin lỗi", "đoạn 2")));
        when(collector.collect(eq("genk.vn"), anyString())).thenThrow(new java.io.IOException("RSS down"));
        when(analyzer.analyzeSentiment(any(), eq("Tin tốt"), any(), any()))
                .thenReturn(GeminiSentimentResult.builder().label("positive").score(0.9).reason("ok").build());
        when(analyzer.analyzeSentiment(any(), eq("Tin lỗi"), any(), any()))
                .thenThrow(new RuntimeException("429 Too Many Requests"));

        NewsScanResponse response = service.scanByKeyword(" Vinfast ");

        assertEquals("Vinfast", response.getKeyword());
        assertEquals(2, response.getMatchedCount());
        var good = response.getMatches().stream().filter(m -> m.getTitle().equals("Tin tốt")).findFirst().orElseThrow();
        assertEquals("positive", good.getSentimentLabel());
        assertEquals("tuoitre.vn", good.getSourceDomain());
        assertEquals("đoạn 1", good.getDescription());
        var bad = response.getMatches().stream().filter(m -> m.getTitle().equals("Tin lỗi")).findFirst().orElseThrow();
        assertEquals("unknown", bad.getSentimentLabel());
    }

    @Test
    void missingApiKeyFailsTheWholeScan() throws Exception {
        when(collector.collect(anyString(), anyString())).thenReturn(List.of());
        when(collector.collect(eq("vnexpress.net"), anyString()))
                .thenReturn(List.of(new Article("https://vnexpress.net/1.html", "t", "c")));
        when(analyzer.analyzeSentiment(any(), any(), any(), any())).thenThrow(new IllegalStateException("Missing GEMINI API key"));

        assertThrows(IllegalStateException.class, () -> service.scanByKeyword("x"));
    }

    @Test
    void blankKeywordIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.scanByKeyword(" "));
    }

    @Test
    void neverCallsTheAiMoreThanTheLimit() throws Exception {
        List<Article> many = java.util.stream.IntStream.range(0, 15)
                .mapToObj(i -> new Article("https://dantri.com.vn/" + i + ".htm", "t" + i, "c")).toList();
        when(collector.collect(anyString(), anyString())).thenReturn(many);
        when(analyzer.analyzeSentiment(any(), any(), any(), any()))
                .thenReturn(GeminiSentimentResult.builder().label("neutral").build());

        assertEquals(NewsMonitoringService.MAX_AI_CALLS, service.scanByKeyword("x").getMatchedCount());
        verify(analyzer, times(NewsMonitoringService.MAX_AI_CALLS)).analyzeSentiment(any(), any(), any(), any());
    }
}
