package com.dev.engine;

import com.dev.dto.PriceResultResponse;
import com.dev.dto.ScrapeEvidence;
import com.dev.parser.StructuredPriceExtractor;
import com.dev.parser.VietnamesePriceParser;
import com.dev.service.ScraperFacadeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Scraper giá dùng chung cho mọi website (dán URL bất kỳ).
 * Thứ tự ưu tiên: CSS selector cấu hình trong crawler_domain_config, rồi dữ liệu có cấu trúc
 * (JSON-LD schema.org Product, meta product:price, itemprop=price).
 * Domain chưa cấu hình thì tải tĩnh trước; nếu không thấy giá mới mở trình duyệt (Playwright).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GenericSelectorPriceScraper implements PriceScraper {

    private final ScraperFacadeService scraperFacadeService;

    @Override
    public boolean supports(String platform) {
        return platform == null
                || PlatformDetector.GENERIC.equalsIgnoreCase(platform)
                || "WEBSITE".equalsIgnoreCase(platform);
    }

    @Override
    public boolean isFallback() {
        return true;
    }

    @Override
    public PriceResultResponse fetchPrice(String url) {
        ScraperFacadeService.ScrapeOutput output = scraperFacadeService.scrapeWithHtml(url);
        PriceResultResponse result = toResult(url, output);

        if (result.effectivePrice() == null && !output.dynamic()) {
            log.info("Tải tĩnh không thấy giá trên {}, thử lại bằng trình duyệt", url);
            try {
                result = toResult(url, scraperFacadeService.scrapeDynamic(url));
            } catch (RuntimeException e) {
                log.warn("Cào động thất bại cho {}: {}", url, e.getMessage());
            }
        }
        if (result.effectivePrice() == null) {
            log.warn("Không tìm thấy giá trên {}", url);
        }
        return result;
    }

    static PriceResultResponse toResult(String url, ScraperFacadeService.ScrapeOutput output) {
        String html = output.html();
        Map<String, String> fields = output.fields();
        Document doc = Jsoup.parse(html == null ? "" : html, url);
        StructuredPriceExtractor.Offer offer = StructuredPriceExtractor.extract(doc);

        BigDecimal price = VietnamesePriceParser.parse(fields.get("price"));
        BigDecimal regular = null;
        if (price == null) {
            price = offer.price();
            regular = offer.regularPrice();
        }
        boolean onSale = price != null && regular != null && regular.compareTo(price) > 0;

        String name = StructuredPriceExtractor.firstNonBlank(
                fields.get("productName"),
                offer.name(),
                StructuredPriceExtractor.pageTitle(doc)
        );

        return new PriceResultResponse(
                onSale ? regular : price,
                onSale ? price : null,
                price,
                offer.inStock(),
                null,
                price != null && price.signum() > 0,
                new ScrapeEvidence(html, "text/html; charset=UTF-8"),
                name
        );
    }
}
