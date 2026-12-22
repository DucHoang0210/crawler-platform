package com.dev.shopping;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Thế Giới Di Động. robots.txt yêu cầu cách 5 giây giữa hai lần gọi nên chỉ mở ít trang và mở lần lượt. */
@Component
public class TgddShoppingSource extends MwgShoppingSource {

    private final long delayMillis;
    private long nextCall;

    TgddShoppingSource(ShoppingHttpClient http, MwgSearch search, ObjectMapper mapper,
                       @Value("${crawler.shopping.tgdd-delay-ms:5000}") long delayMillis) {
        super(http, search, mapper);
        this.delayMillis = delayMillis;
    }

    @Override
    public String code() {
        return "TGDD";
    }

    @Override
    public String displayName() {
        return "Thế Giới Di Động";
    }

    @Override
    public String domain() {
        return "thegioididong.com";
    }

    @Override
    String productUrl(MwgSearch.Product product) {
        return "https://www.thegioididong.com/" + (product.laptop() ? "laptop/" : "dtdd/") + product.slug();
    }

    @Override
    int maxPages() {
        return 4;
    }

    @Override
    int parallelPages() {
        return 1;
    }

    /** Dùng chung cho mọi người đang tìm, không phải mỗi lượt tìm một đồng hồ riêng. */
    @Override
    void waitTurn() {
        long wait;
        synchronized (this) {
            long now = System.currentTimeMillis();
            wait = Math.max(0, nextCall - now);
            nextCall = now + wait + delayMillis;
        }
        sleep(wait);
    }
}
