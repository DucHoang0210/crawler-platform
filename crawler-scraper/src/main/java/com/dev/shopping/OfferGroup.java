package com.dev.shopping;

import java.util.List;

/** Các nơi bán cùng một phiên bản, đã xếp theo giá. Chỉ so sánh giá trong cùng một nhóm. */
public record OfferGroup(
        String label,
        Integer storageGb,
        Integer ramGb,
        String cpu,
        ItemCondition condition,
        List<ComparedOffer> offers
) {
    /**
     * @param reasons vì sao được chọn là đáng mua nhất, rỗng với các nơi bán khác
     * @param warning điều người mua nên kiểm tra trước, null nếu không có
     */
    public record ComparedOffer(Offer offer, boolean cheapest, boolean bestValue, List<String> reasons, String warning) {
    }
}
