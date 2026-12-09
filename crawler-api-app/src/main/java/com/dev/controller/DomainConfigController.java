package com.dev.controller;

import com.dev.domain.DomainConfig;
import com.dev.repository.DomainConfigRepository;
import com.dev.service.ScraperFacadeService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Locale;

/**
 * Cấu hình CSS selector theo domain cho các trang mà scraper tự động không đọc được giá.
 * Cấu hình dùng chung cho mọi tenant (bảng public.crawler_domain_config).
 */
@RestController
@RequestMapping("/api/v1/domain-configs")
@RequiredArgsConstructor
public class DomainConfigController {

    private final DomainConfigRepository repository;
    private final ScraperFacadeService scraperFacadeService;

    public record DomainConfigRequest(
            String domain,
            String priceSelector,
            String productNameSelector,
            Boolean dynamic,
            Integer timeoutMs
    ) {
    }

    @GetMapping
    public List<DomainConfig> list() {
        return repository.findAll();
    }

    @Operation(summary = "Tạo hoặc cập nhật selector cho một domain (ví dụ: shop.example.com)")
    @PutMapping
    public ResponseEntity<DomainConfig> upsert(@RequestBody DomainConfigRequest request) {
        if (request.domain() == null || request.domain().isBlank()) {
            throw new IllegalArgumentException("domain is required");
        }
        String domain = normalize(request.domain());
        DomainConfig config = repository.findByDomainIgnoreCase(domain).orElseGet(() -> {
            DomainConfig c = new DomainConfig();
            c.setDomain(domain);
            return c;
        });
        config.setPriceSelector(blankToNull(request.priceSelector()));
        config.setProductNameSelector(blankToNull(request.productNameSelector()));
        config.setDynamic(Boolean.TRUE.equals(request.dynamic()));
        config.setTimeoutMs(request.timeoutMs() != null ? request.timeoutMs() : 5000);
        DomainConfig saved = repository.save(config);
        scraperFacadeService.clearConfigCache();
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        repository.deleteById(id);
        scraperFacadeService.clearConfigCache();
        return ResponseEntity.noContent().build();
    }

    /** "https://www.Shop.vn/abc" -> "shop.vn" (khớp UrlUtils.extractDomain). */
    static String normalize(String raw) {
        String d = raw.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "");
        int slash = d.indexOf('/');
        if (slash >= 0) {
            d = d.substring(0, slash);
        }
        return d.startsWith("www.") ? d.substring(4) : d;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
