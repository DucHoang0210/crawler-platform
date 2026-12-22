package com.dev.shopping;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Những gì đọc được từ một tên sản phẩm (hoặc câu tìm kiếm): dòng máy, dung lượng, RAM, CPU, mới/cũ, phụ kiện.
 * null nghĩa là tên không ghi rõ, không phải "không có".
 */
public record ProductSpec(
        DeviceType type,
        String brand,
        List<String> modelTokens,
        Integer storageGb,
        Integer ramGb,
        String cpu,
        String gpu,
        boolean fiveG,
        ItemCondition condition,
        boolean accessory
) {

    private static final Set<String> BRANDS = Set.of(
            "apple", "samsung", "xiaomi", "oppo", "vivo", "realme", "honor", "nokia", "tecno", "infinix", "google",
            "huawei", "nothing", "oneplus", "sony", "motorola", "tcl", "itel", "masstel", "asus", "acer", "dell", "hp",
            "lenovo", "msi", "lg", "gigabyte", "microsoft");

    /** Từ không giúp phân biệt dòng máy. */
    private static final Set<String> NOISE = Set.of(
            "dien", "thoai", "smartphone", "may", "tinh", "xach", "tay", "laptop", "notebook", "chinh", "hang", "phan",
            "phoi", "nhap", "khau", "vn", "a", "vna", "viet", "nam", "ban", "quoc", "te", "moi", "new", "seal", "nguyen",
            "100", "galaxy", "z", "5g", "4g", "lte", "sim", "inch", "inches", "gb", "ram", "rom", "ssd", "bo", "nho",
            "mau", "den", "trang", "xanh", "do", "vang", "tim", "hong", "bac", "xam", "titan", "titanium", "gia", "re",
            "mua", "kiem", "cu", "dep", "like", "99", "win", "windows", "core", "intel", "amd", "chip", "san", "pham");

    /** "12GB - 256GB", "8/128GB". Số không kèm GB phải là mức RAM có thật và không phải đời máy ("iPhone 15 - 128GB"). */
    private static final Pattern PAIR = Pattern.compile("(?<![\\d.])(?:(?<!iphone )(?<!note )(2|3|4|6|8|12|16|18|24|32|36|48|64)\\s*[/+]"
            + "|(\\d{1,2})\\s*(?:gb|g)\\s*[/+-])\\s*(\\d{1,4})\\s*(gb|g|tb|ssd)\\b");
    private static final Pattern CAPACITY = Pattern.compile("(?<![\\d.a-z])(\\d{1,4})\\s*(gb|tb|g|ssd)\\b(\\s*ram\\b)?");
    private static final Pattern RAM_BEFORE = Pattern.compile("\\bram\\s*(\\d{1,2})\\s*(?:gb|g)?\\b");

    private static final Pattern CPU = Pattern.compile(
            "\\b(?:(core\\s+)?ultra\\s+([579])(?:\\s+\\d{3}[a-z]{0,2})?"
                    + "|core\\s+([3579])[\\s-]+(\\d{3}(?!\\d*\\s*[gt]b)[a-z]{0,2})"
                    + "|i([3579])(?:[\\s-]*(\\d{4,5}[a-z]{0,2}\\d?))?"
                    + "|(?:ryzen(?:\\s+ai)?|r)\\s*([3579])(?:(?:\\s+ai)?[\\s-]*(\\d{3,4}(?!\\d*\\s*[gt]b)[a-z]{0,2}))?"
                    + "|m([1-9])(?:\\s+(pro|max|ultra))?)(?![a-z0-9])");

    /** Card rời, hoặc số nhân GPU của chip Apple ("8GPU", "GPU 10 lõi"). */
    private static final Pattern GPU = Pattern.compile(
            "\\b(rtx|gtx|rx)\\s*(\\d{4})(?:\\s*(ti|super))?\\b|\\b(\\d{1,2})(?:[\\s-]*core)?\\s*gpu\\b|\\bgpu\\s+(\\d{1,2})\\s+(?:loi|nhan)");

    /** "RTX 5060 8GB": đây là bộ nhớ của card, không phải RAM máy. */
    private static final Pattern GPU_MEMORY = Pattern.compile("\\b((?:rtx|gtx|rx)\\s*\\d{4}(?:\\s*(?:ti|super))?)\\s+(?:4|6|8|12|16|24)\\s*gb?\\b");
    private static final Pattern WINDOWS = Pattern.compile("\\bwin(?:dows)?\\s*1[01](?:\\s*(?:pro|home))?\\b");

    private static final Pattern LAPTOP = Pattern.compile(
            "\\b(laptop|macbook|vivobook|zenbook|expertbook|proart|thinkpad|thinkbook|ideapad|legion|loq|yoga|inspiron|"
                    + "vostro|latitude|xps|alienware|pavilion|victus|omen|elitebook|probook|envy|omnibook|aspire|nitro|"
                    + "predator|swift|tuf|katana|gram|rog(?! phone))\\b");
    private static final Pattern PHONE = Pattern.compile(
            "\\b(dien thoai|smartphone|iphone|galaxy|redmi|poco|reno|rog phone|pixel|oppo|vivo|realme|honor|tecno|"
                    + "infinix|nokia|xiaomi)\\b");
    /** Thiết bị khác, không thuộc phạm vi điện thoại và laptop. */
    private static final Pattern OTHER_DEVICE = Pattern.compile(
            "\\b(ipad|airpods|airtag|galaxy tab|xiaomi pad|redmi pad|may tinh bang|dong ho|smartwatch|apple watch|galaxy watch|"
                    + "buds|tai nghe|loa|tivi|smart tv|man hinh may tinh|may in|robot|dich vu|bao hanh mo rong|care plus|applecare)\\b");

    private static final Pattern ACCESSORY_START = Pattern.compile(
            "^(?:combo\\s+|bo\\s+|set\\s+|\\d+\\s+)*(o?p lung|op|bao da|vo|case|kinh|cuong luc|mieng dan|dan|tam dan|film|skin|decal|"
                    + "cap|cu sac|sac|bo sac|adapter|dau|day|pin|ban phim|chuot|tui|balo|gia do|de tan nhiet|quat|vi|"
                    + "ram|o cung|the nho|but|tay cam|man hinh|camera|micro|microphone|gay|moc|khung|khay|hub|phu kien|nap lung|linh kien|"
                    + "tan nhiet|long den|ban le)\\b");
    private static final Pattern FOR_DEVICE = Pattern.compile(
            "\\b(?:cho|danh cho|dung cho|for)\\s+(?:cac\\s+)?(?:dong\\s+)?(?:may\\s+)?"
                    + "(?:dien thoai|laptop|macbook|iphone|ip|samsung|galaxy|xiaomi|redmi|oppo|vivo|realme|asus|dell|hp|acer|lenovo|apple|mac)\\b");

    private static final Pattern USED = Pattern.compile(
            "\\b(da kich hoat|dkh|da qua su dung|qua su dung|like new|likenew|refurbished|tan trang|trung bay|"
                    + "doi bao hanh|sieu luot|may luot|hang cu|may cu|9\\d\\s?%|cu dep|cu tray xuoc|cu xuoc can)");
    private static final Pattern CU_WITH_ACCENT = Pattern.compile("(?iu)(?<!\\p{L})cũ(?!\\p{L})");

    public static ProductSpec parse(String raw) {
        String original = Normalizer.normalize(raw == null ? "" : raw, Normalizer.Form.NFC);
        String text = normalize(original);

        boolean accented = original.codePoints().anyMatch(c -> c > 127 && Character.isLetter(c));
        boolean used = USED.matcher(text).find()
                || CU_WITH_ACCENT.matcher(original).find()
                || (!accented && text.matches(".*\\bcu\\b(?! sac).*"));

        boolean accessory = ACCESSORY_START.matcher(text).find()
                || FOR_DEVICE.matcher(text).find()
                || OTHER_DEVICE.matcher(text).find();

        DeviceType type = LAPTOP.matcher(text).find() ? DeviceType.LAPTOP
                : PHONE.matcher(text).find() ? DeviceType.PHONE
                : DeviceType.UNKNOWN;

        Integer[] memory = readMemory(GPU_MEMORY.matcher(text).replaceAll("$1"));
        if (memory[1] == null) {
            memory = readMemory(text); // "RTX 4050, 16GB, 512GB": số sau tên card lại chính là RAM
        }

        String cpu = null;
        String rest = text;
        // Chip chỉ là thông số phân biệt với laptop; "redmi m5", "poco m6 pro" là tên điện thoại
        if (type != DeviceType.PHONE) {
            Matcher m = CPU.matcher(text);
            if (m.find()) {
                cpu = cpuName(m);
                rest = m.replaceAll(" ");
            }
        }
        String gpu = type == DeviceType.PHONE ? null : gpuName(text);
        rest = WINDOWS.matcher(rest).replaceAll(" "); // "Win 11 Pro" không phải máy dòng Pro
        rest = GPU.matcher(rest).replaceAll(" ");
        rest = RAM_BEFORE.matcher(rest).replaceAll(" ");
        rest = PAIR.matcher(rest).replaceAll(" ");
        rest = CAPACITY.matcher(rest).replaceAll(" ");
        rest = rest.replaceAll("\\b\\d+\\s*(?:cpu|gpu|mah|hz|w|mp|nits?)\\b", " ").replaceAll("[^a-z0-9.]+", " ");

        String brand = null;
        List<String> tokens = new ArrayList<>();
        for (String token : rest.trim().split("\\s+")) {
            token = token.replaceAll("^\\.+|\\.+$", "");
            if (token.isEmpty()) {
                continue;
            }
            if (BRANDS.contains(token)) {
                brand = brand == null ? token : brand;
            } else if (!NOISE.contains(token)) {
                tokens.add(token);
            }
        }
        if (brand == null) {
            brand = impliedBrand(text);
        }
        return new ProductSpec(type, brand, List.copyOf(tokens), memory[0], memory[1], cpu, gpu,
                text.matches(".*\\b5g\\b.*"), used ? ItemCondition.USED : ItemCondition.NEW, accessory);
    }

    /** Bổ sung thông số lấy từ bảng thông số của trang khi tên không ghi. */
    public ProductSpec withDetails(String storageText, String ramText, String cpuText, String gpuText, Boolean used) {
        Integer storage = storageGb != null ? storageGb : firstCapacity(storageText, 32);
        Integer ram = ramGb != null ? ramGb : firstCapacity(ramText, 1);
        String chip = cpu;
        if (chip == null && type == DeviceType.LAPTOP && cpuText != null) {
            Matcher m = CPU.matcher(normalize(cpuText));
            chip = m.find() ? cpuName(m) : null;
        }
        String graphics = gpu == null && type == DeviceType.LAPTOP && gpuText != null ? gpuName(normalize(gpuText)) : gpu;
        return new ProductSpec(type, brand, modelTokens, storage, ram, chip, graphics, fiveG,
                Boolean.TRUE.equals(used) ? ItemCondition.USED : condition, accessory);
    }

    /** Thay bộ nhớ bằng của phiên bản cụ thể; null thì giữ nguyên. */
    ProductSpec withMemory(Integer storage, Integer ram) {
        return new ProductSpec(type, brand, modelTokens, storage != null ? storage : storageGb, ram != null ? ram : ramGb,
                cpu, gpu, fiveG, condition, accessory);
    }

    ProductSpec withCondition(ItemCondition value) {
        return new ProductSpec(type, brand, modelTokens, storageGb, ramGb, cpu, gpu, fiveG, value, accessory);
    }

    /** Chữ thường, bỏ dấu, thống nhất các cách viết hay gặp của cùng một dòng máy. */
    static String normalize(String raw) {
        String s = Normalizer.normalize(raw.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        s = s.replace('\u00a0', ' ').replaceAll("[\u2010\u2011–—]", "-").replaceAll("[\"”″’'()\\[\\]|,_™®]", " ");
        s = s.replaceAll("\\bpro\\s*max\\b|\\bprm\\b", "pro max");
        s = s.replaceAll("\\b(?:ip|iphone)\\s*(\\d{1,2}|x[sr]?|se|air)", "iphone $1");
        s = s.replaceAll("\\b(iphone \\d{1,2})(pro|plus|mini)\\b", "$1 $2");
        s = s.replaceAll("\\b([a-z]{1,2}\\d{1,3}|(?:iphone|note|xiaomi) \\d{1,2})\\+", "$1 plus ");
        s = s.replaceAll("\\b(fold|flip|note|reno|redmi|poco|vivobook|zenbook|macbook)(\\d)", "$1 $2");
        s = s.replaceAll("\\bmac book\\b", "macbook").replaceAll("\\bvivo book\\b", "vivobook");
        return s.replaceAll("\\s+", " ").trim();
    }

    private static Integer[] readMemory(String text) {
        Integer storage = null;
        Integer ram = null;

        Matcher before = RAM_BEFORE.matcher(text);
        if (before.find()) {
            ram = Integer.valueOf(before.group(1));
        }
        Matcher pair = PAIR.matcher(text);
        if (pair.find()) {
            int second = gigabytes(pair.group(3), pair.group(4));
            if (second >= 32) {
                String first = pair.group(1) != null ? pair.group(1) : pair.group(2);
                return new Integer[]{second, ram != null ? ram : Integer.valueOf(first)};
            }
        }
        List<Integer> others = new ArrayList<>();
        Matcher m = CAPACITY.matcher(text);
        while (m.find()) {
            // "5g", "4g" là mạng, không phải dung lượng
            if ("g".equals(m.group(2)) && Integer.parseInt(m.group(1)) < 6) {
                continue;
            }
            int gb = gigabytes(m.group(1), m.group(2));
            if (m.group(3) != null) {
                ram = gb;
            } else {
                others.add(gb);
            }
        }
        int max = others.stream().mapToInt(Integer::intValue).max().orElse(0);
        if (max >= 64 || (max >= 32 && others.size() > 1)) {
            storage = max;
        }
        if (ram == null) {
            for (int gb : others) {
                if (gb <= 64 && (storage == null || gb < storage)) {
                    ram = gb;
                    break;
                }
            }
        }
        return new Integer[]{storage, ram};
    }

    /** Lấy số đầu tiên hợp lệ: phần sau thường là "nâng cấp tối đa 4TB" hoặc cỡ khe M.2 2242. */
    private static Integer firstCapacity(String text, int min) {
        if (text == null) {
            return null;
        }
        Matcher m = CAPACITY.matcher(normalize(text));
        while (m.find()) {
            int gb = gigabytes(m.group(1), m.group(2));
            if (gb >= min && gb != 2242 && gb != 2280 && gb != 2230) {
                return gb;
            }
        }
        return null;
    }

    private static String gpuName(String text) {
        Matcher m = GPU.matcher(text);
        if (!m.find()) {
            return null;
        }
        if (m.group(1) != null) {
            return (m.group(1) + " " + m.group(2) + (m.group(3) == null ? "" : " " + m.group(3))).toUpperCase(Locale.ROOT);
        }
        return "GPU " + (m.group(4) != null ? m.group(4) : m.group(5)) + " nhân";
    }

    private static int gigabytes(String number, String unit) {
        int value = Integer.parseInt(number);
        return "tb".equals(unit) ? value * 1024 : value;
    }

    private static String cpuName(Matcher m) {
        if (m.group(2) != null) {
            return "Core Ultra " + m.group(2);
        }
        if (m.group(3) != null) {
            return "Core " + m.group(3) + suffix(m.group(4));
        }
        if (m.group(5) != null) {
            return "Core i" + m.group(5) + suffix(m.group(6));
        }
        if (m.group(7) != null) {
            return "Ryzen " + m.group(7) + suffix(m.group(8));
        }
        String tier = m.group(10);
        return "M" + m.group(9) + (tier == null ? "" : " " + Character.toUpperCase(tier.charAt(0)) + tier.substring(1));
    }

    private static String suffix(String model) {
        return model == null ? "" : "-" + model.toUpperCase(Locale.ROOT);
    }

    private static String impliedBrand(String text) {
        if (text.matches(".*\\b(iphone|macbook)\\b.*")) {
            return "apple";
        }
        if (text.matches(".*\\bgalaxy\\b.*")) {
            return "samsung";
        }
        if (text.matches(".*\\b(redmi|poco)\\b.*")) {
            return "xiaomi";
        }
        if (text.matches(".*\\b(vivobook|zenbook|tuf|rog|expertbook)\\b.*")) {
            return "asus";
        }
        return null;
    }

    /** Đủ rõ để tìm: có ít nhất một từ chỉ dòng máy kèm số hiệu hoặc một từ thứ hai. */
    public boolean specificEnough() {
        Set<String> distinct = new LinkedHashSet<>(modelTokens);
        return distinct.size() >= 2
                || (distinct.size() == 1 && (brand != null || cpu != null) && !List.of("iphone", "macbook").contains(modelTokens.get(0)))
                || (distinct.size() == 1 && cpu != null);
    }

    /** Câu ngắn gọn để gửi cho ô tìm kiếm của sàn. */
    public String searchText() {
        List<String> words = new ArrayList<>();
        if (brand != null && !modelTokens.contains("iphone") && !modelTokens.contains("macbook")) {
            words.add(brand);
        }
        words.addAll(modelTokens);
        if (cpu != null) {
            words.add(cpu.toLowerCase(Locale.ROOT));
        }
        if (gpu != null && !gpu.startsWith("GPU")) {
            words.add(gpu.toLowerCase(Locale.ROOT));
        }
        return String.join(" ", words);
    }
}
