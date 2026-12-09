package com.dev.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlatformDetectorTest {

    @Test
    void detectsKnownShops() {
        assertEquals("TIKI", PlatformDetector.detect("https://tiki.vn/abc-p1.html"));
        assertEquals("TGDD", PlatformDetector.detect("https://www.thegioididong.com/dtdd/iphone-15"));
        assertEquals("DMX", PlatformDetector.detect("https://www.dienmayxanh.com/tivi/x"));
        assertEquals("GENERIC", PlatformDetector.detect("https://cellphones.com.vn/iphone-15.html"));
        assertEquals("GENERIC", PlatformDetector.detect("not a url"));
    }

    @Test
    void resolveKeepsExplicitPlatform() {
        assertEquals("DEMO", PlatformDetector.resolve("demo", "https://tiki.vn/a-p1.html"));
        assertEquals("TIKI", PlatformDetector.resolve("AUTO", "https://tiki.vn/a-p1.html"));
        assertEquals("TIKI", PlatformDetector.resolve(" ", "https://tiki.vn/a-p1.html"));
    }
}
