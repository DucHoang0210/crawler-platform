package com.dev.shopping;

import java.math.BigDecimal;

/** Một nơi bán. Trường null nghĩa là trang không công khai dữ liệu đó. */
public record Offer(
        String source,
        String sourceName,
        String name,
        String url,
        String imageUrl,
        BigDecimal price,
        BigDecimal originalPrice,
        Integer storageGb,
        Integer ramGb,
        String cpu,
        String gpu,
        boolean fiveG,
        String option,
        ItemCondition condition,
        Double rating,
        Integer reviewCount,
        Integer soldCount,
        Integer stockQuantity,
        boolean inStock,
        String sellerName,
        boolean trustedSeller,
        /** false khi trang không ghi rõ phiên bản người mua yêu cầu. */
        boolean versionConfirmed
) {

    /** Trong hai màu của cùng phiên bản, giữ màu còn hàng, rồi tới màu rẻ hơn. */
    static Offer better(Offer a, Offer b) {
        if (a.inStock() != b.inStock()) {
            return a.inStock() ? a : b;
        }
        return b.price().compareTo(a.price()) < 0 ? b : a;
    }
}
