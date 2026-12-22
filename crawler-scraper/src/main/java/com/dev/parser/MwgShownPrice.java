package com.dev.parser;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Giá người mua thấy trên trang TGDĐ/ĐMX: ô "Tạm tính", hoặc dòng "Giá:" ở trang giới thiệu riêng của máy cao cấp.
 * Ưu tiên hơn giá JSON-LD: có sản phẩm ghi 34.170.000đ trong JSON-LD trong khi trang bán 31.990.000đ.
 */
public final class MwgShownPrice {

    private static final Pattern PRICE = Pattern.compile("(\\d{1,3}(?:\\.\\d{3})+)\\s*[đ₫]");

    private MwgShownPrice() {
    }

    /** null khi trang không hiện giá theo hai cách trên. */
    public static BigDecimal find(Document document) {
        Element label = document.selectFirst("div:matchesOwn(^Tạm tính$), span:matchesOwn(^Giá:$)");
        Element value = label == null ? null : label.nextElementSibling();
        Matcher m = PRICE.matcher(value == null ? "" : value.text());
        return m.find() ? new BigDecimal(m.group(1).replace(".", "")) : null;
    }
}
