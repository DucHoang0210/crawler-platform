package com.dev.shopping;

import com.dev.shopping.OfferGroup.ComparedOffer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OfferComparerTest {

    private static Offer offer(String name, long price, boolean inStock, boolean trusted, Double rating, Integer reviews, Integer sold) {
        ProductSpec s = ProductSpec.parse(name);
        return new Offer("X", "X", name, "https://x/" + name, null, BigDecimal.valueOf(price), null, s.storageGb(), s.ramGb(),
                s.cpu(), s.gpu(), s.fiveG(), null, s.condition(), rating, reviews, sold, null, inStock, "Shop", trusted, true);
    }

    private static ComparedOffer best(OfferGroup group) {
        return group.offers().stream().filter(ComparedOffer::bestValue).findFirst().orElseThrow();
    }

    private static ComparedOffer cheapest(OfferGroup group) {
        return group.offers().stream().filter(ComparedOffer::cheapest).findFirst().orElseThrow();
    }

    @Test
    void neverComparesDifferentVersions() {
        List<OfferGroup> groups = OfferComparer.compare(List.of(
                offer("iPhone 15 128GB", 20_000_000, true, true, null, null, null),
                offer("iPhone 15 256GB", 23_000_000, true, true, null, null, null),
                offer("iPhone 15 128GB Cũ đẹp", 14_000_000, true, true, null, null, null)));
        assertEquals(List.of("128GB · Máy mới", "256GB · Máy mới", "128GB · Máy cũ"),
                groups.stream().map(OfferGroup::label).toList());
    }

    @Test
    void separatesRamNetworkAndLaptopScreen() {
        assertEquals(2, OfferComparer.compare(List.of(
                offer("Samsung Galaxy A18 4GB/128GB", 6_000_000, true, true, null, null, null),
                offer("Samsung Galaxy A18 6GB/128GB", 7_000_000, true, true, null, null, null))).size());
        assertEquals(2, OfferComparer.compare(List.of(
                offer("Samsung Galaxy A07 4GB/128GB", 3_900_000, true, true, null, null, null),
                offer("Samsung Galaxy A07 5G 4GB/128GB", 4_500_000, true, true, null, null, null))).size());
        assertEquals(2, OfferComparer.compare(List.of(
                offer("MacBook Air M3 13 inch 16GB 512GB", 28_000_000, true, true, null, null, null),
                offer("MacBook Air M3 15 inch 16GB 512GB", 33_000_000, true, true, null, null, null))).size());
    }

    @Test
    void separatesLaptopsByGraphicsCard() {
        assertEquals(2, OfferComparer.compare(List.of(
                offer("Laptop Lenovo LOQ i7-13650HX 16GB 512GB RTX 4050", 30_000_000, true, true, null, null, null),
                offer("Laptop Lenovo LOQ i7-13650HX 16GB 512GB RTX 5050 8GB", 36_000_000, true, true, null, null, null))).size());
    }

    @Test
    void listingsMissingTheSameDetailsShareOneGroup() {
        List<OfferGroup> groups = OfferComparer.compare(List.of(
                offer("Laptop Acer Nitro i5 16GB 512GB", 20_000_000, true, true, null, null, null),
                offer("Laptop Acer Nitro i7 16GB 512GB", 25_000_000, true, true, null, null, null),
                offer("Laptop Acer Nitro 16GB 512GB a", 22_000_000, true, true, null, null, null),
                offer("Laptop Acer Nitro 16GB 512GB b", 23_000_000, true, true, null, null, null)));
        assertEquals(3, groups.size());
        assertEquals(3, groups.stream().map(OfferGroup::label).distinct().count());
    }

    @Test
    void listingWithoutRamJoinsTheOnlyFittingVersion() {
        assertEquals(1, OfferComparer.compare(List.of(
                offer("Samsung Galaxy S26 256GB", 21_000_000, true, true, null, null, null),
                offer("Samsung Galaxy S26 12GB/256GB", 22_000_000, true, true, null, null, null))).size());
    }

    @Test
    void trustedSellerWinsWhenSlightlyMoreExpensive() {
        OfferGroup group = OfferComparer.compare(List.of(
                offer("iPhone 15 128GB a", 20_000_000, true, false, null, null, null),
                offer("iPhone 15 128GB b", 20_300_000, true, true, 4.9, 200, 1500))).get(0);
        assertEquals(20_000_000, cheapest(group).offer().price().longValue());
        assertEquals(20_300_000, best(group).offer().price().longValue());
        assertTrue(best(group).reasons().get(0).contains("300.000đ"), best(group).reasons().toString());
    }

    @Test
    void muchCheaperOfferStillWins() {
        OfferGroup group = OfferComparer.compare(List.of(
                offer("iPhone 15 128GB a", 17_000_000, true, false, null, null, null),
                offer("iPhone 15 128GB b", 21_000_000, true, true, 5.0, 200, 1500))).get(0);
        assertEquals(17_000_000, best(group).offer().price().longValue());
    }

    @Test
    void neverRecommendsOutOfStockOrSuspiciousPrice() {
        OfferGroup group = OfferComparer.compare(List.of(
                offer("iPhone 15 128GB a", 2_000_000, true, true, null, null, null),
                offer("iPhone 15 128GB b", 19_000_000, false, true, null, null, null),
                offer("iPhone 15 128GB c", 20_000_000, true, true, null, null, null))).get(0);
        assertEquals(20_000_000, cheapest(group).offer().price().longValue());
        assertEquals(20_000_000, best(group).offer().price().longValue());
        assertNotNull(group.offers().get(0).warning());
        assertNotNull(group.offers().get(1).warning());
    }

    @Test
    void dentedUsedPhoneIsNotBestValueJustForBeingCheapest() {
        OfferGroup group = OfferComparer.compare(List.of(
                offer("iPhone 15 128GB - Cũ Xước Cấn", 13_490_000, true, true, null, null, null),
                offer("iPhone 15 128GB - Cũ Đẹp", 14_290_000, true, true, null, null, null))).get(0);
        assertEquals(13_490_000, cheapest(group).offer().price().longValue());
        assertEquals(14_290_000, best(group).offer().price().longValue());
        assertNotNull(cheapest(group).warning());
    }
}
