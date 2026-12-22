package com.dev.shopping;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Quyết định một sản phẩm trên sàn có đúng là thứ người mua đang tìm không. */
public final class ProductMatcher {

    public enum Match {
        /** Đúng sản phẩm và đúng phiên bản. */
        EXACT,
        /** Đúng dòng máy nhưng trang không ghi rõ phiên bản, người mua phải tự kiểm tra. */
        UNSURE,
        NO
    }

    /** Có thêm một trong các từ này là đã thành máy khác ("iPhone 15" và "iPhone 15 Pro"). */
    private static final Set<String> VARIANTS = Set.of(
            "pro", "max", "plus", "ultra", "mini", "fe", "lite", "edge", "air", "se", "fold", "flip", "note", "neo",
            "turbo", "prime", "power", "go", "slim", "active", "lock", "redmi", "poco", "reno", "find", "nord",
            "rog", "tuf", "x", "s", "e", "t", "gt", "play", "zoom", "trifold");

    private ProductMatcher() {
    }

    public static Match match(ProductSpec query, ProductSpec candidate) {
        if (candidate.accessory()) {
            return Match.NO;
        }
        if (query.type() != DeviceType.UNKNOWN && candidate.type() != DeviceType.UNKNOWN
                && query.type() != candidate.type()) {
            return Match.NO;
        }
        if (query.brand() != null && candidate.brand() != null && !query.brand().equals(candidate.brand())) {
            return Match.NO;
        }
        if (!sameModel(query, candidate)) {
            return Match.NO;
        }
        if (query.fiveG() && !candidate.fiveG() && networkMatters(query)) {
            return Match.NO;
        }

        boolean unsure = false;
        if (query.storageGb() != null) {
            if (candidate.storageGb() == null) {
                unsure = true;
            } else if (!query.storageGb().equals(candidate.storageGb())) {
                return Match.NO;
            }
        }
        if (query.ramGb() != null) {
            if (candidate.ramGb() == null) {
                unsure = true;
            } else if (!query.ramGb().equals(candidate.ramGb())) {
                return Match.NO;
            }
        }
        if (query.cpu() != null) {
            if (candidate.cpu() == null) {
                unsure = true;
            } else if (!sameCpu(query.cpu(), candidate.cpu())) {
                return Match.NO;
            }
        }
        if (query.gpu() != null) {
            if (candidate.gpu() == null) {
                unsure = true;
            } else if (!query.gpu().equals(candidate.gpu())) {
                return Match.NO;
            }
        }
        return unsure ? Match.UNSURE : Match.EXACT;
    }

    private static boolean sameModel(ProductSpec query, ProductSpec candidate) {
        List<String> wanted = query.modelTokens();
        List<String> actual = candidate.modelTokens();
        for (String token : actual) {
            if (VARIANTS.contains(token) && !wanted.contains(token)) {
                return false;
            }
        }
        // Nitro, TUF, LOQ... vốn là máy gaming nên có ghi hay không cũng vậy; riêng Vivobook Gaming là dòng khác
        if (actual.contains("vivobook") && actual.contains("gaming") != wanted.contains("gaming")) {
            return false;
        }
        if (candidate.type() == DeviceType.LAPTOP || query.type() == DeviceType.LAPTOP) {
            // Tên laptop đảo thứ tự tùy trang nên chỉ cần đủ từ
            // và "15" cũng là máy ghi màn hình 15.6 inch
            return wanted.stream().allMatch(token -> actual.contains(token)
                    || (token.matches("1[1-8]") && actual.stream().anyMatch(a -> a.matches(token + "\\.\\d")
                    // Mã Vivobook có sẵn cỡ màn hình: X1404VA là 14 inch; E1504FA là dòng Vivobook Go
                    || (actual.contains("vivobook") && a.matches("[a-df-z]" + token + "\\d{2}[a-z]*")))));
        }
        return Collections.indexOfSubList(actual, wanted) >= 0;
    }

    /** Với dòng phổ thông, bản 4G và 5G là hai máy khác nhau; với iPhone, Galaxy S/Z thì "5G" chỉ là cách ghi. */
    static boolean networkMatters(ProductSpec spec) {
        return spec.type() != DeviceType.LAPTOP
                && !spec.modelTokens().contains("iphone")
                && !spec.modelTokens().contains("fold")
                && !spec.modelTokens().contains("flip")
                && spec.modelTokens().stream().noneMatch(t -> t.matches("s\\d{2}"));
    }

    private static boolean sameCpu(String wanted, String actual) {
        // "Core i5" khớp mọi i5; "M3" không khớp "M3 Pro"
        return actual.equals(wanted) || actual.startsWith(wanted + "-");
    }
}
