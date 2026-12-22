package com.dev.source;

import com.dev.dto.PriceResultResponse;
import com.dev.dto.ScrapeEvidence;
import com.dev.engine.PriceScraper;
import com.dev.engine.StaticScraper;
import com.dev.parser.MwgShownPrice;
import com.dev.parser.StructuredPriceExtractor;
import com.dev.parser.VietnamesePriceParser;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Thế Giới Di Động và Điện Máy Xanh (cùng hệ thống, cùng giao diện).
 * Trang render sẵn giá trong HTML nên chỉ cần tải tĩnh, không cần trình duyệt.
 */
@Component
@RequiredArgsConstructor
public class TgddPriceScraper implements PriceScraper {

    /** Selector giá hiện tại, thử lần lượt (giao diện mới trước, cũ sau). */
    static final List<String> CURRENT_PRICE = List.of(
            ".box-price-present",
            ".bs_price strong",
            ".box-price .price-present",
            ".price-present",
            ".box-price strong"
    );
    static final List<String> OLD_PRICE = List.of(
            ".box-price-old",
            ".bs_price em",
            ".box-price .price-old",
            ".price-old"
    );

    private final StaticScraper staticScraper;

    @Override
    public boolean supports(String source) {
        return "TGDD".equalsIgnoreCase(source)
                || "THEGIOIDIDONG".equalsIgnoreCase(source)
                || "DMX".equalsIgnoreCase(source)
                || "DIENMAYXANH".equalsIgnoreCase(source);
    }

    @Override
    public PriceResultResponse fetchPrice(String url) {
        String html = staticScraper.scrape(url);
        return parse(Jsoup.parse(html, url), html);
    }

    static PriceResultResponse parse(Document doc, String html) {
        BigDecimal current = MwgShownPrice.find(doc);
        if (current == null) {
            current = firstPrice(doc, CURRENT_PRICE);
        }
        BigDecimal old = firstPrice(doc, OLD_PRICE);
        StructuredPriceExtractor.Offer structured = StructuredPriceExtractor.extract(doc);

        if (current == null) {
            current = structured.price();
        }
        if (current == null || current.signum() <= 0) {
            throw new IllegalStateException(
                    "Không tìm thấy giá trên trang TGDĐ/ĐMX (có thể sản phẩm ngừng kinh doanh hoặc giao diện đã đổi)");
        }
        boolean onSale = old != null && old.compareTo(current) > 0;

        String name = StructuredPriceExtractor.firstNonBlank(
                StructuredPriceExtractor.text(doc, "h1"),
                structured.name()
        );

        return new PriceResultResponse(
                onSale ? old : current,
                onSale ? current : null,
                current,
                detectStock(doc, structured.inStock()),
                StructuredPriceExtractor.text(doc, ".box-price-percent"),
                true,
                new ScrapeEvidence(html, "text/html; charset=UTF-8"),
                name
        );
    }

    private static BigDecimal firstPrice(Document doc, List<String> selectors) {
        for (String selector : selectors) {
            Element el = doc.selectFirst(selector);
            if (el != null) {
                BigDecimal price = VietnamesePriceParser.parse(el.ownText().isBlank() ? el.text() : el.ownText());
                if (price != null && price.signum() > 0) {
                    return price;
                }
            }
        }
        return null;
    }

    private static Boolean detectStock(Document doc, Boolean structured) {
        String status = StructuredPriceExtractor.firstNonBlank(
                StructuredPriceExtractor.text(doc, ".productstatus"),
                StructuredPriceExtractor.text(doc, ".box_saving .tag-hethang"));
        String text = Normalizer.normalize(
                status == null ? "" : status,
                Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        if (text.contains("het hang") || text.contains("ngung kinh doanh")) {
            return false;
        }
        return structured != null ? structured : Boolean.TRUE;
    }
}
