package com.dev.service;

import com.dev.cache.RedisFallback;
import com.dev.shopping.ShoppingCacheStore.Entry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class RedisShoppingCacheStoreTest {

    private final JdbcShoppingCacheStore database = mock(JdbcShoppingCacheStore.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedisFallback fallback = new RedisFallback();
    private final RedisShoppingCacheStore store = new RedisShoppingCacheStore(database, redis, fallback);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void readsRedisWithoutTouchingTheDatabase() {
        when(values.get("crawler:local:shopping:search|x")).thenReturn("1000\n{\"a\":\n1}");
        Entry entry = store.get("search|x").orElseThrow();
        assertEquals("{\"a\":\n1}", entry.payload());
        assertEquals(Instant.ofEpochMilli(1000), entry.fetchedAt());
        verifyNoInteractions(database);
    }

    @Test
    void copiesFreshRowsToRedisForTheRemainingTimeOnly() {
        when(database.get("search|x")).thenReturn(Optional.of(new Entry("p", Instant.now().minus(Duration.ofMinutes(20)))));
        assertEquals("p", store.get("search|x").orElseThrow().payload());
        verify(values).set(anyString(), anyString(), argThat((Duration d) -> d.toMinutes() >= 9 && d.toMinutes() <= 10));

        when(database.get("search|old")).thenReturn(Optional.of(new Entry("p", Instant.now().minus(Duration.ofHours(2)))));
        assertTrue(store.get("search|old").isPresent());
        verify(values, times(1)).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void siteCatalogsStayInTheDatabase() {
        store.get("CELLPHONES:catalog");
        store.put("CELLPHONES:catalog", "p");
        verify(database).put("CELLPHONES:catalog", "p");
        verifyNoInteractions(redis);
    }

    @Test
    void worksWithoutRedisAndStopsAskingForAWhile() {
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        when(database.get("search|x")).thenReturn(Optional.of(new Entry("p", Instant.now())));
        assertEquals("p", store.get("search|x").orElseThrow().payload());
        assertEquals("p", store.get("search|x").orElseThrow().payload());
        store.put("search|x", "q");
        verify(database).put("search|x", "q");
        verify(values, times(1)).get(anyString());
    }

    @Test
    void rateLimitStillAppliesWithoutRedis() {
        when(values.increment(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        RateLimitService limits = new RateLimitService(redis, fallback);
        assertTrue(limits.allow("a", 2, Duration.ofMinutes(1)));
        assertTrue(limits.allow("a", 2, Duration.ofMinutes(1)));
        assertFalse(limits.allow("a", 2, Duration.ofMinutes(1)));
        assertTrue(limits.allow("b", 2, Duration.ofMinutes(1)));
    }
}
