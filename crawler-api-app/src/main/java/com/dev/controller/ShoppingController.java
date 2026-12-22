package com.dev.controller;

import com.dev.exception.RateLimitExceededException;
import com.dev.service.RateLimitService;
import com.dev.service.ShoppingSearchService;
import com.dev.service.ShoppingSearchService.ShoppingSearchResponse;
import com.dev.shopping.ItemCondition;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;

/** Dành cho người mua: cần đăng nhập nhưng không cần X-Tenant-ID. */
@RestController
@RequestMapping("/api/v1/shopping")
@RequiredArgsConstructor
public class ShoppingController {

    private static final int SEARCHES_PER_MINUTE = 20;

    private final ShoppingSearchService shoppingSearchService;
    private final RateLimitService rateLimitService;

    @Operation(summary = "Các trang bán hàng đang được tìm")
    @GetMapping("/sources")
    public List<ShoppingSearchService.Shop> sources() {
        return shoppingSearchService.shops();
    }

    @Operation(summary = "Tìm một điện thoại hoặc laptop trên các trang bán hàng và so sánh nơi bán")
    @GetMapping("/search")
    public ShoppingSearchResponse search(@RequestParam("q") String query,
                                         @RequestParam(required = false) ItemCondition condition,
                                         Authentication authentication) {
        if (!rateLimitService.allow("shopping-search:" + authentication.getName(), SEARCHES_PER_MINUTE,
                Duration.ofMinutes(1))) {
            throw new RateLimitExceededException("Bạn tìm hơi nhanh, hãy thử lại sau một phút");
        }
        return shoppingSearchService.search(query, condition);
    }
}
