package com.dev.parser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chuyển chuỗi giá hiển thị trên web Việt Nam thành BigDecimal.
 *
 * Hỗ trợ các dạng thường gặp:
 * "1.299.000₫", "1,299,000 đ", "₫1.299.000", "Giá: 250.000 VNĐ",
 * "1.299.000 - 1.599.000" (lấy giá đầu tiên), "1,2 triệu", "1.5tr", "999k",
 * "1 299 000", "1.299.000,00", "199000".
 */
public final class VietnamesePriceParser {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1_000);

    // Một số: chữ số, có thể xen dấu chấm, phẩy hoặc khoảng trắng đơn giữa các nhóm.
    // Đơn vị (nếu có) phải đứng riêng, không dính vào chữ phía sau ("k" trong "kho" không tính).
    private static final Pattern PRICE_TOKEN = Pattern.compile(
            "(\\d+(?:[.,\\s]\\d+)*)(?:\\s*(trieu|tr|nghin|ngan|k)(?![a-z]))?"
    );

    private VietnamesePriceParser() {
    }

    public static BigDecimal parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }

        String text = stripAccents(raw).toLowerCase(Locale.ROOT)
                .replace(' ', ' ')
                .replaceAll("\\s+", " ");

        Matcher matcher = PRICE_TOKEN.matcher(text);
        if (!matcher.find()) {
            return null;
        }

        String number = matcher.group(1).trim();
        String unit = matcher.group(2);

        try {
            if (unit != null) {
                BigDecimal base = parseDecimal(number);
                BigDecimal multiplier = switch (unit) {
                    case "trieu", "tr" -> MILLION;
                    default -> THOUSAND;
                };
                return base.multiply(multiplier).setScale(0, RoundingMode.HALF_UP);
            }
            return parsePlain(number);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Số không có đơn vị: phân biệt dấu ngăn cách hàng nghìn và dấu thập phân.
     */
    private static BigDecimal parsePlain(String number) {
        String s = number.replace(" ", "");
        int lastDot = s.lastIndexOf('.');
        int lastComma = s.lastIndexOf(',');

        if (lastDot < 0 && lastComma < 0) {
            return new BigDecimal(s);
        }

        if (lastDot >= 0 && lastComma >= 0) {
            // Có cả hai: dấu xuất hiện sau cùng là dấu thập phân nếu theo sau 1-2 chữ số
            char decimalSep = lastDot > lastComma ? '.' : ',';
            int decimalPos = Math.max(lastDot, lastComma);
            int fractionDigits = s.length() - decimalPos - 1;
            if (fractionDigits >= 1 && fractionDigits <= 2) {
                String integerPart = s.substring(0, decimalPos).replaceAll("[.,]", "");
                String fraction = s.substring(decimalPos + 1);
                return new BigDecimal(integerPart + "." + fraction);
            }
            return new BigDecimal(s.replaceAll("[.,]", ""));
        }

        char sep = lastDot >= 0 ? '.' : ',';
        String[] groups = s.split(Pattern.quote(String.valueOf(sep)));
        boolean thousandsGrouping = groups.length > 1 && groups[0].length() <= 3;
        for (int i = 1; i < groups.length && thousandsGrouping; i++) {
            thousandsGrouping = groups[i].length() == 3;
        }

        if (thousandsGrouping) {
            return new BigDecimal(String.join("", groups));
        }
        if (groups.length == 2) {
            // Ví dụ "12.5" hoặc "12,50": dấu thập phân
            return new BigDecimal(groups[0] + "." + groups[1]);
        }
        return new BigDecimal(s.replace(String.valueOf(sep), ""));
    }

    /**
     * Số đi kèm đơn vị (triệu, k...): dấu chấm hoặc phẩy cuối cùng là dấu thập phân,
     * trừ khi nó ngăn cách nhóm 3 chữ số ("1.500k" = 1500k).
     */
    private static BigDecimal parseDecimal(String number) {
        String s = number.replace(" ", "");
        int pos = Math.max(s.lastIndexOf('.'), s.lastIndexOf(','));
        if (pos < 0) {
            return new BigDecimal(s);
        }
        String fraction = s.substring(pos + 1);
        if (fraction.length() == 3) {
            return new BigDecimal(s.replaceAll("[.,]", ""));
        }
        String integerPart = s.substring(0, pos).replaceAll("[.,]", "");
        return new BigDecimal(integerPart + "." + fraction);
    }

    private static String stripAccents(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return normalized.replace('đ', 'd').replace('Đ', 'D');
    }
}
