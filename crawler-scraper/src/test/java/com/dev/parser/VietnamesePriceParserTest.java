package com.dev.parser;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class VietnamesePriceParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1.299.000₫            | 1299000",
            "1,299,000 đ           | 1299000",
            "₫1.299.000            | 1299000",
            "Giá: 250.000 VNĐ      | 250000",
            "1.299.000 - 1.599.000 | 1299000",
            "1,2 triệu             | 1200000",
            "1.5tr                 | 1500000",
            "999k                  | 999000",
            "1.500k                | 1500000",
            "1 299 000 đ           | 1299000",
            "1.299.000,00          | 1299000.00",
            "199000                | 199000",
            "12.5                  | 12.5",
            "Còn 5 sản phẩm        | 5",
            "Đặt trước 2.490.000đ  | 2490000",
            "Còn 5 kho             | 5"
    })
    void parsesCommonFormats(String raw, String expected) {
        assertEquals(0, new BigDecimal(expected).compareTo(VietnamesePriceParser.parse(raw)),
                () -> "raw=" + raw);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Liên hệ", "Hết hàng"})
    void returnsNullWhenNoNumber(String raw) {
        assertNull(VietnamesePriceParser.parse(raw));
    }
}
