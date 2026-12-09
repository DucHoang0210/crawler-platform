package com.dev.service;

import com.dev.engine.DynamicScraper;
import com.dev.engine.StaticScraper;
import com.dev.domain.DomainConfig;
import com.dev.parser.HTMLParser;
import com.dev.repository.DomainConfigRepository;
import com.dev.util.UrlUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ScraperFacadeService {
    private static final Logger log = LoggerFactory.getLogger(ScraperFacadeService.class);

    @Autowired
    private StaticScraper staticScraper;

    @Autowired
    private DynamicScraper dynamicScraper;

    @Autowired
    private HTMLParser htmlParser;

    @Autowired
    private DomainConfigRepository domainConfigRepository;

    // Cache cấu hình domain có hạn 60 giây: giảm query DB nhưng vẫn nhận cấu hình mới mà không cần restart
    private static final long CONFIG_CACHE_TTL_MS = 60_000;

    private final Map<String, CachedConfig> configCache = new ConcurrentHashMap<>();

    private record CachedConfig(DomainConfig config, long loadedAt) {
        boolean isFresh() {
            return System.currentTimeMillis() - loadedAt < CONFIG_CACHE_TTL_MS;
        }
    }

    /**
     * Phương thức cào tự động nhận diện Dynamic/Static dựa vào DB
     */
    public Map<String, String> executeScraping(String url) {
        return scrapeWithHtml(url).fields();
    }

    /**
     * Cào trang và trả về cả HTML gốc (dùng làm bằng chứng crawl) lẫn các field đã parse.
     */
    public ScrapeOutput scrapeWithHtml(String url) {
        String domain = UrlUtils.extractDomain(url);
        DomainConfig config = getDomainConfig(domain);

        Map<String, String> effectiveSelectors = buildSelectorsFromConfig(config);
        log.info("Scrape URL: {}, domain: {}, isDynamic: {}, selectors: {}",
                url, domain, config.isDynamic(), effectiveSelectors);

        String html;
        if (config.isDynamic()) {
            int timeout = config.getTimeoutMs() != null ? config.getTimeoutMs() : 5000;
            html = dynamicScraper.scrape(url, timeout, effectiveSelectors);
        } else {
            html = staticScraper.scrape(url);
        }

        return new ScrapeOutput(html, htmlParser.parseData(html, effectiveSelectors), config.isDynamic());
    }

    /**
     * Ép cào bằng trình duyệt (Playwright), dùng khi tải tĩnh không thấy giá.
     */
    public ScrapeOutput scrapeDynamic(String url) {
        DomainConfig config = getDomainConfig(UrlUtils.extractDomain(url));
        Map<String, String> effectiveSelectors = buildSelectorsFromConfig(config);
        int timeout = config.getTimeoutMs() != null ? config.getTimeoutMs() : 5000;
        String html = dynamicScraper.scrape(url, timeout, effectiveSelectors);
        return new ScrapeOutput(html, htmlParser.parseData(html, effectiveSelectors), true);
    }

    public record ScrapeOutput(String html, Map<String, String> fields, boolean dynamic) {
    }

    private Map<String, String> buildSelectorsFromConfig(DomainConfig config) {
        Map<String, String> selectors = new LinkedHashMap<>();
        if (hasSelector(config.getPriceSelector())) {
            selectors.put("price", config.getPriceSelector());
        }
        if (hasSelector(config.getProductNameSelector())) {
            selectors.put("productName", config.getProductNameSelector());
        }
        if (hasSelector(config.getTitleSelector())) {
            selectors.put("title", config.getTitleSelector());
        }
        if (hasSelector(config.getDescriptionSelector())) {
            selectors.put("description", config.getDescriptionSelector());
        }
        return selectors;
    }

    private boolean hasSelector(String rawSelector) {
        if (rawSelector == null) {
            return false;
        }
        String[] candidates = rawSelector.split("\\|\\|");
        for (String candidate : candidates) {
            if (candidate != null && !candidate.trim().isBlank()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lấy cấu hình từ Cache -> DB -> Mặc định (tải tĩnh)
     */
    private DomainConfig getDomainConfig(String domain) {
        CachedConfig cached = configCache.get(domain);
        if (cached != null && cached.isFresh()) {
            return cached.config();
        }

        DomainConfig config = domainConfigRepository.findByDomainIgnoreCase(domain)
                .orElseGet(() -> {
                    DomainConfig defaultConfig = new DomainConfig();
                    defaultConfig.setDomain(domain);
                    // Mặc định tải tĩnh (nhanh, không cần trình duyệt); nếu không thấy giá,
                    // GenericSelectorPriceScraper sẽ tự thử lại bằng Playwright.
                    defaultConfig.setDynamic(false);
                    defaultConfig.setTimeoutMs(5000);
                    return defaultConfig;
                });

        configCache.put(domain, new CachedConfig(config, System.currentTimeMillis()));
        return config;
    }

    /**
     * Hàm dùng để xoá Cache khi có cập nhật cấu hình mới trong DB
     */
    public void clearConfigCache() {
        configCache.clear();
    }
}