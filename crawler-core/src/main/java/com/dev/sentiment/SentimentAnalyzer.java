package com.dev.sentiment;

import com.dev.dto.GeminiSentimentResult;

/**
 * Chấm cảm xúc của một bài báo đối với từ khóa: positive, negative hoặc neutral.
 * Gemini là bản đang dùng; mô hình PhoBERT tự train (thư mục ml) sẽ là một bản khác của interface này.
 */
public interface SentimentAnalyzer {

    /**
     * @param content các đoạn trong bài có nhắc tới từ khóa, không phải toàn bộ bài
     */
    GeminiSentimentResult analyzeSentiment(String keyword, String title, String content, String sourceUrl);
}
