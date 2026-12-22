package com.dev.shopping;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/** Điện Máy Xanh. */
@Component
public class DmxShoppingSource extends MwgShoppingSource {

    DmxShoppingSource(ShoppingHttpClient http, MwgSearch search, ObjectMapper mapper) {
        super(http, search, mapper);
    }

    @Override
    public String code() {
        return "DMX";
    }

    @Override
    public String displayName() {
        return "Điện Máy Xanh";
    }

    @Override
    public String domain() {
        return "dienmayxanh.com";
    }

    @Override
    String productUrl(MwgSearch.Product product) {
        return MwgSearch.SITE + (product.laptop() ? "laptop/" : "dien-thoai/") + product.slug();
    }

    @Override
    int maxPages() {
        return 6;
    }

    @Override
    int parallelPages() {
        return 2;
    }
}
