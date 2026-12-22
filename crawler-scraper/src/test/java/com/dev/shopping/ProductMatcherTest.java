package com.dev.shopping;

import com.dev.shopping.ProductMatcher.Match;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

/** Phần lớn tên lấy nguyên văn từ Tiki và CellphoneS ngày 22/12/2026. */
class ProductMatcherTest {

    @ParameterizedTest(name = "{0} / {1} => {2}")
    @CsvSource(delimiter = ';', value = {
            // iPhone: dung lượng, đời máy, phụ kiện
            "iphone 15 128gb; iPhone 15 128GB | Chính hãng VN/A; EXACT",
            "iPhone 15 - 128GB; iPhone 15 128GB | Chính hãng VN/A; EXACT",
            "iphone 16/128gb; iPhone 16 128GB | Chính hãng VN/A; EXACT",
            "ip15 128g; iPhone 15 128GB | Chính hãng VN/A; EXACT",
            "iphone 15 128gb; iPhone 15 256GB | Chính hãng VN/A; NO",
            "iphone 15 128gb; iPhone 15 Pro 128GB | Chính hãng VN/A; NO",
            "iphone 15 128gb; iPhone 15 Plus 128GB | Chính hãng VN/A; NO",
            "iphone 15 128gb; iPhone 16 128GB | Chính hãng VN/A; NO",
            "iphone 15 128gb; Apple iPhone 15; UNSURE",
            "iphone 15 pro 256gb; iPhone 15 Pro Max 256GB | Chính hãng VN/A; NO",
            "iphone 15 promax 256gb; iPhone 15 Pro Max 256GB | Chính hãng VN/A; EXACT",
            "iphone 15; Ốp dẻo mỏng dành cho iPhone 15 / 15 Plus / 15 Pro / 15 Pro Max - Hàng chính hãng; NO",
            "iphone 15; Combo 2 kính cường lực Gor cho iPhone 15 - Hàng Chính Hãng; NO",
            "iphone 15; Ví MAG SAFE Dành Cho iPhone 15/ 14/ 13; NO",
            "iphone 15; Cường lực iPhone 15 WiWU HD Smooth Screen Protector; NO",
            "iphone 17 pro max 256gb; Apple iPhone 17 Pro Max  - Xanh đậm - 256GB; EXACT",
            "iphone 17 pro max 1tb; Apple iPhone 17 Pro Max  - Bạc - 256GB; NO",
            // Samsung
            "samsung s24 256gb; Điện thoại Samsung Galaxy S25 Ultra (12GB/ 256GB) - Hàng Chính Hãng; NO",
            "samsung s25 ultra 256gb; Điện thoại Samsung Galaxy S25 Ultra (12GB/ 256GB) - Hàng Chính Hãng; EXACT",
            "galaxy s26 plus; Điện thoại Samsung Galaxy S26+ (12GB/256GB) - Hàng chính hãng; EXACT",
            "galaxy s26; Điện thoại Samsung Galaxy S26+ (12GB/256GB) - Hàng chính hãng; NO",
            "galaxy s26; Điện Thoại Samsung Galaxy S26 FE (8/128GB) - Hàng chính hãng; NO",
            "samsung fold 4 256gb; Điện thoại Samsung Galaxy Z Fold4 5G (12GB/256GB) - Hàng chính hãng; EXACT",
            "samsung a07 5g 128gb; Điện thoại Samsung Galaxy A07 5G (4GB/128GB) - Hàng chính hãng; EXACT",
            "samsung a18 5g; Điện thoại Samsung Galaxy A18 LTE (4GB/128GB) - Hàng chính hãng; NO",
            "samsung a18 6gb; Điện thoại Samsung Galaxy A18 LTE (4GB/128GB) - Hàng chính hãng; NO",
            // Xiaomi: tên hãng không được làm lẫn hai dòng
            "xiaomi 15 256gb; Xiaomi Redmi Note 15 8GB 256GB; NO",
            "xiaomi 15 256gb; Xiaomi 15T 12GB 256GB; NO",
            "redmi note 15; Xiaomi Redmi Note 15 Pro 8GB 256GB; NO",
            // Laptop
            "asus vivobook 14 16gb 512gb; Laptop Asus VivoBook X1404VA-EB355W (Core 7 150U/16GB RAM/512GB SSD/14 FHD/Win11/Bạc); EXACT",
            "asus vivobook 15; Laptop Asus VivoBook X1404VA-EB355W (Core 7 150U/16GB RAM/512GB SSD/14 FHD/Win11/Bạc); NO",
            // Tên thật từ Phong Vũ, GearVN, HACOM, MediaMart
            "asus vivobook 14 16gb 512gb; Laptop Asus Vivobook 14 X1404VA-EB355W (Core 7 150U/ 16GB/ 512GB/ Win 11 Home); EXACT",
            "acer nitro rtx 4050 16gb; Laptop Acer Gaming Nitro ProPanel ANV15-52-50RB (Core 5 210H/ GeForce RTX™ 4050/ 16GB/ 512GB/ Windows 11 Home SL); EXACT",
            "acer nitro rtx 5060 16gb; Laptop gaming Acer Nitro ProPanel AN16S-61-R7ZJ (Ryzen AI 7 350/ RTX 5060 8GB/ 16GB/ 512GB/ 16.0\" 2K+/ Win 11); EXACT",
            "acer nitro rtx 5060 8gb ram; Laptop gaming Acer Nitro ProPanel AN16S-61-R7ZJ (Ryzen AI 7 350/ RTX 5060 8GB/ 16GB/ 512GB/ 16.0\" 2K+/ Win 11); NO",
            "acer nitro 32gb 512gb; Laptop Acer Nitro V 16S AI ANV16S-71-75LR (NH.QXCSV.002) (Core 7 240H/32GB RAM DDR5/512GB SSD/RTX 5060 8GB/16 inch 2K 180Hz/Win 11/Đen); EXACT",
            "asus vivobook 16 16gb 512gb; Laptop ASUS Vivobook 16 M1652DA-MB212W/R5-3501U/16GB/512GB/16WUXGA/Win 11; EXACT",
            "macbook air m3 16gb 512gb; MacBook Air M3 15 inch 2024 16GB - 512GB | Chính hãng Apple Việt Nam; EXACT",
            "macbook air m2; Apple Macbook Air 13 Inch M5 (10CPU - 8GPU - 16GB/ 512GB); NO",
            "macbook air; Apple Macbook Air 13 Inch M5 (10CPU - 8GPU - 16GB/ 512GB); EXACT",
            "macbook pro m4; MacBook Pro 14 M4 Pro 24GB 512GB; NO",
            "macbook air m2; Bộ Dán Full dành cho MacBook Air M2 MOCOLL 5 In 1; NO",
            "macbook air m2; Pin (Battery for) A2669 dành cho MacBook Air 13\" M2 Retina; NO",
            "laptop asus vivobook 15; Laptop ASUS Vivobook 15 X1504MA-BQ632W; EXACT",
            "laptop asus vivobook 15; Laptop Asus VivoBook X515JA Core i3-1005G1/8GB/256GB/15.6\"HD/Win 10/Màu Xám Mới 100%; EXACT",
            "laptop asus vivobook 14; Laptop Asus VivoBook X515JA Core i3-1005G1/8GB/256GB/15.6\"HD/Win 10/Màu Xám Mới 100%; NO",
            "laptop asus vivobook 15; Laptop ASUS Vivobook Go 15 E1504FA-BQ340W; NO",
            "laptop asus vivobook 15; Bàn phím dùng cho Laptop ASUS VivoBook 15 X505BA X505; NO",
            "laptop asus vivobook 15; Sạc dành cho Laptop Asus VivoBook Pro 15 M3500QC; NO",
            "laptop acer nitro 5; Laptop Acer Gaming Nitro 5 Tiger AN515-58-52SP; EXACT",
            "asus tuf a15; Laptop ASUS TUF Gaming A15 FA506NCG-HN329W; EXACT",
            "lenovo loq rtx 4050; Laptop Lenovo LOQ 15IRX9 i5-13450HX 16GB 512GB RTX 4050 6GB; EXACT",
            "lenovo loq rtx 4050; Laptop Lenovo LOQ 15IRX9 i5-13450HX 16GB 512GB RTX 5050 8GB; NO",
            "laptop asus vivobook; Laptop ASUS Gaming VivoBook K3605ZC-RP564W; NO",
            "laptop asus vivobook 15 i5; Laptop ASUS Vivobook 15 X1504VA i7-1355U/16GB/512GB; NO",
            "laptop asus vivobook 15 i5; Laptop ASUS Vivobook 15 X1504VA i5-1335U/16GB/512GB; EXACT",
    })
    void matchesOnlyTheRightProduct(String query, String name, Match expected) {
        assertEquals(expected, ProductMatcher.match(ProductSpec.parse(query), ProductSpec.parse(name)),
                () -> ProductSpec.parse(query) + "\n" + ProductSpec.parse(name));
    }

    @ParameterizedTest(name = "{0} => {1}GB/{2}GB")
    @CsvSource(delimiter = ';', nullValues = "-", value = {
            "Điện Thoại Samsung Galaxy S26 FE (8/128GB); 128; 8",
            "Samsung Galaxy A27 5G 6GB/128GB; 128; 6",
            "Laptop Asus VivoBook X515JA Core i3-1005G1/8GB/256GB/15.6\"HD/Win 10; 256; 8",
            "Laptop Asus Vivobook F415E i3-1115G4/8GB/128SSD/UHD Graphics/14\"FHD; 128; 8",
            "Laptop Lenovo LOQ i5 16GB 1TB RTX 4050 6GB; 1024; 16",
            "Laptop Lenovo 16GB/1TB; 1024; 16",
            "Laptop HP ram 32GB 512GB; 512; 32",
            "Samsung Galaxy A07 5G; -; -",
            "iPhone 15 Pro 1TB; 1024; -",
    })
    void readsStorageAndRam(String name, Integer storage, Integer ram) {
        ProductSpec spec = ProductSpec.parse(name);
        assertEquals(storage, spec.storageGb());
        assertEquals(ram, spec.ramGb());
    }

    @ParameterizedTest(name = "{0} => {1}")
    @CsvSource(delimiter = ';', value = {
            "iPhone 15 Pro 128GB 2 Sim - Cũ đẹp; USED",
            "iPhone 15 Pro 128GB - Đổi bảo hành (VN/A); USED",
            "iphone 15 256gb cu tray xuoc; USED",
            "dien thoai samsung galaxy s25 5g 12gb 256gb cu dkh; USED",
            "iphone 17 256gb hang trung bay; USED",
            "iPhone 15 128GB cũ; USED",
            "iPhone 17 256GB | Chính hãng; NEW",
            "Laptop Asus VivoBook X515JA/8GB/256GB/Màu Xám Mới 100%-Hàng Chính Hãng; NEW",
    })
    void readsCondition(String name, ItemCondition expected) {
        assertEquals(expected, ProductSpec.parse(name).condition());
    }

    @Test
    void vagueQueriesAreRejected() {
        assertFalse(ProductSpec.parse("iphone").specificEnough());
        assertFalse(ProductSpec.parse("samsung").specificEnough());
        assertFalse(ProductSpec.parse("điện thoại 128gb").specificEnough());
        assertTrue(ProductSpec.parse("iphone 15").specificEnough());
        assertTrue(ProductSpec.parse("samsung s24").specificEnough());
        assertTrue(ProductSpec.parse("macbook air").specificEnough());
        assertTrue(ProductSpec.parse("macbook m4").specificEnough());
    }

    @ParameterizedTest(name = "{0} => {1}")
    @CsvSource(delimiter = ';', nullValues = "-", value = {
            "Laptop ASUS Vivobook 15 X1504MA Intel Core 5-320; Core 5-320",
            "Laptop Acer Swift Core Ultra 7 155H 16GB 512GB; Core Ultra 7",
            "Laptop HP Victus Ryzen 5 7535HS 16GB; Ryzen 5-7535HS",
            "Laptop Dell Inspiron i7-1355U; Core i7-1355U",
            "MacBook Pro 14 M4 Pro 24GB 512GB; M4 Pro",
            "Xiaomi Poco M6 Pro 8GB 256GB; -",
    })
    void readsLaptopCpu(String name, String expected) {
        assertEquals(expected, ProductSpec.parse(name).cpu());
    }

    @Test
    void usesSpecTableWhenNameIsSilent() {
        ProductSpec spec = ProductSpec.parse("Laptop ASUS Gaming VivoBook K3605ZC-RP564W")
                .withDetails("512GB SSD M.2 2242 PCIe 4.0x4 NVMe (Hỗ trợ tối đa 2 ổ M.2 2242 SSD, mỗi ổ tối đa 1TB)",
                        "16GB (tối đa 64GB)", "Intel Core i5-12500H Processor 2.5 GHz", "NVIDIA GeForce RTX 3050 4GB GDDR6", null);
        assertEquals(512, spec.storageGb());
        assertEquals(16, spec.ramGb());
        assertEquals("Core i5-12500H", spec.cpu());
        assertEquals("RTX 3050", spec.gpu());
    }
}
