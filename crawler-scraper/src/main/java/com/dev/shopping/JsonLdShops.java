package com.dev.shopping;

import com.dev.shopping.JsonLdShoppingSource.Shop;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.regex.Pattern;

/** Các trang đọc được bằng JSON-LD. Trước khi thêm trang: xem robots.txt và so giá JSON-LD với giá hiện trên trang. */
@Configuration
@RequiredArgsConstructor
class JsonLdShops {

    /** Tên đường dẫn của điện thoại và laptop ở trang để chung mọi mặt hàng một chỗ. */
    private static final String DEVICES = "(?:laptop|macbook|apple-macbook|may-tinh-xach-tay|may-tinh-apple-macbook"
            + "|dien-thoai|iphone|apple-iphone|samsung-galaxy)-[^/?]+";

    private final ShoppingHttpClient http;
    private final SitemapCatalog catalog;
    private final ObjectMapper mapper;

    @Bean
    ShoppingSource phongVu() {
        String site = "https://phongvu.vn/";
        return source(new Shop("PHONGVU", "Phong Vũ", site, "", List.of(site + "sitemap-collection-products.xml"),
                Pattern.compile(".*-(?:laptop|san-pham-apple|dien-thoai-may-tinh-bang-phu-kien)\\.xml"),
                product(site, DEVICES, ""), null, null, true));
    }

    @Bean
    ShoppingSource gearVn() {
        String site = "https://gearvn.com/";
        return source(new Shop("GEARVN", "GearVN", site, "", List.of(site + "sitemap-products.xml"), null,
                product(site, "products/" + DEVICES, ""), null, null, false));
    }

    @Bean
    ShoppingSource hacom() {
        String site = "https://hacom.vn/";
        return source(new Shop("HACOM", "HACOM", site, "", List.of(site + "sitemap.xml"),
                Pattern.compile(".*/sitemap-product-\\d+\\.xml"), product(site, DEVICES, ""), null, null, false));
    }

    @Bean
    ShoppingSource thinkPro() {
        String site = "https://thinkpro.vn/";
        // Tên chỉ có mã máy; cấu hình nằm ở nút "Chọn phiên bản": "Black / Core 5 210H, 16GB, 512GB / Mới, Sealed"
        return source(new Shop("THINKPRO", "ThinkPro", site, "", List.of(site + "__sitemap__/product.xml"), null,
                product(site, "laptop/[^/?]+", ""), null, "button > span.text-default:matchesOwn(.+ / .+)", false));
    }

    @Bean
    ShoppingSource diDongViet() {
        String site = "https://didongviet.vn/";
        return source(new Shop("DIDONGVIET", "Di Động Việt", site, ".html", List.of(site + "sitemap.xml"),
                Pattern.compile(".*/product-sitemap\\d+\\.xml"),
                product(site, "(?:dien-thoai|may-cu-gia-re|apple-macbook-imac|laptop|laptop-tablet)/[^/?]+", ".html"),
                "/may-cu-gia-re/", null, false));
    }

    @Bean
    ShoppingSource viettelStore() {
        String site = "https://viettelstore.vn/";
        return source(new Shop("VIETTELSTORE", "Viettel Store", site, ".html", List.of(site + "sitemap.xml"), null,
                product(site, "(?:dien-thoai|laptop)/[^/?]+", ".html"), null, null, false));
    }

    @Bean
    ShoppingSource mediaMart() {
        String site = "https://mediamart.vn/";
        return source(new Shop("MEDIAMART", "MediaMart", site, "",
                List.of(site + "sitemap_product_ph.xml", site + "sitemap_product_pm.xml", site + "sitemap_product_pl.xml"), null,
                product(site, "(?:smartphones|laptop)/[^/?]+|" + DEVICES, ""), null, null, true));
    }

    @Bean
    ShoppingSource xtMobile() {
        String site = "https://www.xtmobile.vn/";
        return source(new Shop("XTMOBILE", "XTmobile", site, "", List.of(site + "sitemap-product.xml"), null,
                product(site, "[^/?]+", ""), null, null, false));
    }

    private ShoppingSource source(Shop shop) {
        return new JsonLdShoppingSource(shop, http, catalog, mapper);
    }

    private static Pattern product(String site, String path, String suffix) {
        return Pattern.compile(Pattern.quote(site) + "(" + path + ")" + Pattern.quote(suffix));
    }
}
