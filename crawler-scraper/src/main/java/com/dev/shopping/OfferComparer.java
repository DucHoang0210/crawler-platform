package com.dev.shopping;

import com.dev.shopping.OfferGroup.ComparedOffer;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Gom nơi bán theo phiên bản, rồi chọn "rẻ nhất" và "đáng mua nhất" trong từng nhóm. */
public final class OfferComparer {

    /** Giá dưới nửa mặt bằng của nhóm thường là sai sản phẩm, đặt cọc hoặc hàng giả. */
    private static final double SUSPICIOUS_RATIO = 0.5;

    private OfferComparer() {
    }

    public static List<OfferGroup> compare(List<Offer> offers) {
        List<Bucket> buckets = new ArrayList<>();
        offers.stream()
                .map(offer -> new Entry(offer, Version.of(offer)))
                // Nơi ghi đủ thông số tạo nhóm trước, nơi ghi thiếu ghép vào sau
                .sorted(Comparator.comparingLong((Entry e) -> e.version().known()).reversed())
                .forEach(entry -> {
                    List<Bucket> same = buckets.stream().filter(b -> b.version.equals(entry.version())).toList();
                    List<Bucket> fitting = !same.isEmpty() ? same
                            : buckets.stream().filter(b -> b.version.compatible(entry.version())).toList();
                    if (fitting.size() == 1) {
                        fitting.get(0).offers.add(entry.offer());
                    } else {
                        buckets.add(new Bucket(entry.version(), entry.offer()));
                    }
                });
        return buckets.stream()
                .map(OfferComparer::toGroup)
                .sorted(Comparator.comparing(OfferGroup::condition)
                        .thenComparing(OfferGroup::storageGb, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(OfferGroup::ramGb, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private record Entry(Offer offer, Version version) {
    }

    private record Version(ItemCondition condition, boolean laptop, boolean apple, Integer storage, Integer ram,
                           String cpu, String gpu, String screen, String network) {

        static Version of(Offer offer) {
            ProductSpec spec = ProductSpec.parse(offer.name());
            boolean laptop = spec.type() == DeviceType.LAPTOP;
            String screen = !laptop ? null : spec.modelTokens().stream()
                    .filter(t -> t.matches("1[1-8](\\.\\d)?"))
                    .map(t -> t.substring(0, 2)).findFirst().orElse(null);
            String network = ProductMatcher.networkMatters(spec) ? (offer.fiveG() ? "5G" : "4G") : null;
            return new Version(offer.condition(), laptop, "apple".equals(spec.brand()), offer.storageGb(),
                    offer.ramGb(), laptop ? offer.cpu() : null, laptop ? offer.gpu() : null, screen, network);
        }

        long known() {
            return Stream.of(storage, ram, cpu, gpu, screen).filter(Objects::nonNull).count();
        }

        boolean compatible(Version other) {
            return condition == other.condition && laptop == other.laptop
                    && fits(storage, other.storage) && fits(ram, other.ram) && fits(screen, other.screen) && fits(gpu, other.gpu)
                    && Objects.equals(network, other.network)
                    && (cpu == null || other.cpu == null || cpu.equals(other.cpu)
                    || cpu.startsWith(other.cpu + "-") || other.cpu.startsWith(cpu + "-"));
        }

        private static boolean fits(Object a, Object b) {
            return a == null || b == null || a.equals(b);
        }

        String label() {
            // RAM của iPhone cố định theo đời máy nên không cần nêu
            String memory = Stream.of(ram == null || (apple && !laptop) ? null : "RAM " + ram + "GB",
                            storage == null ? null : storage >= 1024 && storage % 1024 == 0
                                    ? storage / 1024 + "TB" : storage + "GB")
                    .filter(Objects::nonNull).collect(Collectors.joining(" / "));
            return Stream.of(screen == null ? null : screen + " inch", cpu, gpu, memory.isEmpty() ? null : memory,
                            "5G".equals(network) ? "5G" : null,
                            condition == ItemCondition.USED ? "Máy cũ" : "Máy mới")
                    .filter(Objects::nonNull).collect(Collectors.joining(" · "));
        }
    }

    private static final class Bucket {
        private final Version version;
        private final List<Offer> offers = new ArrayList<>();

        private Bucket(Version version, Offer first) {
            this.version = version;
            offers.add(first);
        }
    }

    private static OfferGroup toGroup(Bucket bucket) {
        List<Offer> sorted = bucket.offers.stream().sorted(Comparator.comparing(Offer::price)).toList();
        BigDecimal median = sorted.get(sorted.size() / 2).price();

        List<Offer> eligible = sorted.stream()
                .filter(Offer::inStock)
                .filter(o -> !suspicious(o, median))
                .toList();
        Offer cheapest = eligible.isEmpty() ? null : eligible.get(0);
        Offer best = eligible.stream()
                .max(Comparator.comparingDouble((Offer o) -> score(o, cheapest.price()))
                        .thenComparing(Offer::price, Comparator.reverseOrder()))
                .orElse(null);

        List<ComparedOffer> compared = sorted.stream()
                .map(o -> new ComparedOffer(o, o == cheapest, o == best,
                        o == best ? reasons(o, cheapest, eligible.size()) : List.of(),
                        warning(o, median)))
                .toList();
        Version v = bucket.version;
        return new OfferGroup(v.label(), v.storage(), v.ram(), v.cpu(), v.condition(), compared);
    }

    /** Mỗi trang một nơi bán đại diện, theo mã trang: còn hàng trước, rồi rẻ nhất; bỏ giá thấp bất thường. */
    public static Map<String, Offer> bestPerShop(OfferGroup group) {
        List<Offer> offers = group.offers().stream().map(ComparedOffer::offer).toList();
        BigDecimal median = offers.get(offers.size() / 2).price(); // nhóm đã xếp theo giá
        Map<String, Offer> best = new LinkedHashMap<>();
        offers.stream().filter(o -> !suspicious(o, median)).forEach(o -> best.merge(o.source(), o, Offer::better));
        return best;
    }

    private static boolean suspicious(Offer offer, BigDecimal median) {
        return offer.price().doubleValue() < median.doubleValue() * SUSPICIOUS_RATIO;
    }

    /** Thang 100: giá 60, người bán 15, đánh giá 15, lượt bán 10. Thiếu dữ liệu thì cho điểm trung bình, không trừ. */
    static double score(Offer offer, BigDecimal lowest) {
        double extra = offer.price().doubleValue() / lowest.doubleValue() - 1;
        double price = 60 * Math.max(0, 1 - 4 * extra); // đắt hơn 25% là mất hết điểm giá
        double seller = offer.trustedSeller() ? 15 : 0;
        int reviews = offer.rating() == null || offer.reviewCount() == null ? 0 : offer.reviewCount();
        // Ít đánh giá thì kéo về mức 4 sao, để 1 đánh giá 5 sao không thắng 200 đánh giá 4,8 sao
        double stars = (4.0 * 5 + (reviews == 0 ? 0 : offer.rating() * reviews)) / (5 + reviews);
        double rating = 15 * Math.max(0, (stars - 3) / 2);
        double sold = offer.soldCount() == null ? 5 : 10 * Math.min(1, Math.log10(1 + offer.soldCount()) / 3);
        return price + seller + rating + sold - wearPenalty(offer);
    }

    /** Máy cũ rẻ hơn thường vì xấu hơn, nên không so giá suông giữa máy đẹp và máy cấn móp. */
    private static double wearPenalty(Offer offer) {
        if (offer.condition() != ItemCondition.USED) {
            return 0;
        }
        String name = ProductSpec.normalize(offer.name());
        return name.contains("xuoc can") ? 30 : name.contains("tray xuoc") ? 12 : 0;
    }

    private static String warning(Offer offer, BigDecimal median) {
        if (!offer.inStock()) {
            return "Đang hết hàng";
        }
        if (suspicious(offer, median)) {
            return "Giá thấp bất thường, nên kiểm tra kỹ trước khi mua";
        }
        return wearPenalty(offer) >= 30 ? "Thân máy có vết cấn, nên xem máy trước khi mua" : null;
    }

    private static List<String> reasons(Offer best, Offer cheapest, int choices) {
        List<String> reasons = new ArrayList<>();
        if (choices == 1) {
            reasons.add("Nơi duy nhất còn hàng đúng phiên bản này");
        } else if (best.price().compareTo(cheapest.price()) == 0) {
            reasons.add("Giá thấp nhất trong các nơi còn hàng");
        } else {
            BigDecimal more = best.price().subtract(cheapest.price());
            reasons.add("Đắt hơn nơi rẻ nhất " + NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(more)
                    + (wearPenalty(cheapest) > wearPenalty(best) ? "đ nhưng máy đẹp hơn" : "đ nhưng tổng thể đáng tin hơn"));
        }
        if (best.trustedSeller()) {
            reasons.add("Bán bởi " + best.sellerName() + (best.sellerName().equals(best.sourceName()) ? "" : ", gian hàng chính hãng"));
        }
        if (best.rating() != null && best.reviewCount() != null && best.reviewCount() > 0 && best.rating() >= 4) {
            reasons.add(String.format(Locale.forLanguageTag("vi-VN"), "%.1f sao từ %d đánh giá", best.rating(), best.reviewCount()));
        }
        if (best.soldCount() != null && best.soldCount() >= 10) {
            reasons.add("Đã bán " + best.soldCount());
        }
        return reasons;
    }
}
