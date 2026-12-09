package com.dev.engine;

import java.net.URI;
import java.util.Locale;

/**
 * Nhận diện sàn từ URL, để người dùng chỉ cần dán link mà không phải chọn platform.
 */
public final class PlatformDetector {

    public static final String AUTO = "AUTO";
    public static final String GENERIC = "GENERIC";

    private PlatformDetector() {
    }

    public static String detect(String url) {
        String host = host(url);
        if (host.equals("tiki.vn") || host.endsWith(".tiki.vn")) {
            return "TIKI";
        }
        if (host.equals("thegioididong.com") || host.endsWith(".thegioididong.com")) {
            return "TGDD";
        }
        if (host.equals("dienmayxanh.com") || host.endsWith(".dienmayxanh.com")) {
            return "DMX";
        }
        if (host.contains("shopee.")) {
            return "SHOPEE";
        }
        if (host.contains("lazada.")) {
            return "LAZADA";
        }
        return GENERIC;
    }

    /** platform trống hoặc AUTO thì tự nhận diện, ngược lại giữ nguyên (viết hoa). */
    public static String resolve(String platform, String url) {
        if (platform == null || platform.isBlank() || AUTO.equalsIgnoreCase(platform.trim())) {
            return detect(url);
        }
        return platform.trim().toUpperCase(Locale.ROOT);
    }

    private static String host(String url) {
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }
}
