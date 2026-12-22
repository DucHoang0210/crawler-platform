package com.dev.service;

import com.dev.engine.ScrapeFailedException;
import com.dev.service.ShoppingSearchService.ShoppingSearchResponse;
import com.dev.service.ShoppingSearchService.SourceStatus;
import com.dev.shopping.ItemCondition;
import com.dev.shopping.Offer;
import com.dev.shopping.ProductSpec;
import com.dev.shopping.ShoppingCacheStore;
import com.dev.shopping.ShoppingSource;
import com.dev.shopping.SourceResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

class ShoppingSearchServiceTest {

    private final FakeStore store = new FakeStore();
    private final FakeSource tiki = new FakeSource("TIKI");
    private final FakeSource cellphones = new FakeSource("CELLPHONES");
    private final ShoppingSearchService service =
            new ShoppingSearchService(List.of(tiki, cellphones), store, new ObjectMapper());

    @Test
    void secondSearchUsesSavedResult() {
        assertEquals(SourceStatus.LIVE, status(service.search("iphone 15 128gb", null), 0));
        ShoppingSearchResponse second = service.search("iPhone 15 - 128GB", null);
        assertEquals(SourceStatus.CACHED, status(second, 0));
        assertEquals(1, tiki.calls);
        assertEquals(2, second.groups().get(0).offers().size());
    }

    @Test
    void savedResultIsShownWhenSiteFailsLater() {
        service.search("iphone 15 128gb", null);
        store.age(Duration.ofHours(5));
        tiki.failing = true;
        ShoppingSearchResponse response = service.search("iphone 15 128gb", null);
        assertEquals(SourceStatus.STALE, status(response, 0));
        assertNotNull(response.sources().get(0).message());
        assertEquals(SourceStatus.LIVE, status(response, 1));
        assertEquals(2, response.groups().get(0).offers().size());
    }

    @Test
    void oneFailingSiteDoesNotHideTheOther() {
        tiki.failing = true;
        ShoppingSearchResponse response = service.search("iphone 15 128gb", null);
        assertEquals(SourceStatus.ERROR, status(response, 0));
        assertEquals(1, response.groups().get(0).offers().size());
    }

    @Test
    void conditionComesFromParameterThenFromText() {
        assertEquals(ItemCondition.USED, service.search("iphone 15 cũ", null).understood().condition());
        assertEquals(ItemCondition.USED, service.search("iphone 15", ItemCondition.USED).understood().condition());
        assertEquals(ItemCondition.NEW, service.search("iphone 15", null).understood().condition());
    }

    @Test
    void rejectsVagueAndUnsupportedQueries() {
        for (String text : List.of("", "iphone", "ốp lưng iphone 15", "x".repeat(200))) {
            assertThrows(IllegalArgumentException.class, () -> service.search(text, null), text);
        }
    }

    private static SourceStatus status(ShoppingSearchResponse response, int index) {
        return response.sources().get(index).status();
    }

    private static class FakeSource implements ShoppingSource {
        private final String code;
        private int calls;
        private boolean failing;

        FakeSource(String code) {
            this.code = code;
        }

        @Override
        public String code() {
            return code;
        }

        @Override
        public String displayName() {
            return code;
        }

        @Override
        public String domain() {
            return "fake.vn";
        }

        @Override
        public SourceResult search(ProductSpec query, ItemCondition condition) {
            calls++;
            if (failing) {
                throw new ScrapeFailedException("403", null);
            }
            return new SourceResult(List.of(new Offer(code, code, "iPhone 15 128GB", "https://example.test", null,
                    BigDecimal.TEN, null, 128, null, null, null, false, null, condition, null, null, null, null, true,
                    code, true, true)), 0);
        }
    }

    private static class FakeStore implements ShoppingCacheStore {
        private final Map<String, Entry> entries = new ConcurrentHashMap<>();

        @Override
        public Optional<Entry> get(String key) {
            return Optional.ofNullable(entries.get(key));
        }

        @Override
        public void put(String key, String payload) {
            entries.put(key, new Entry(payload, Instant.now()));
        }

        void age(Duration by) {
            entries.replaceAll((key, entry) -> new Entry(entry.payload(), entry.fetchedAt().minus(by)));
        }
    }
}
