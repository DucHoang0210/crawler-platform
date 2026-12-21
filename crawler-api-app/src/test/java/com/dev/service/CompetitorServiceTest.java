package com.dev.service;

import com.dev.domain.CompetitorListing;
import com.dev.dto.UpdateCompetitorRequest;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CompetitorServiceTest {

    private final CompetitorListingRepository listings = mock(CompetitorListingRepository.class);
    private final CompetitorService service = new CompetitorService(mock(ProductRepository.class), listings);
    private CompetitorListing listing;

    @BeforeEach
    void setUp() {
        listing = CompetitorListing.builder()
                .id(5L).productId(1L).platform("TIKI").competitorName("Tiki")
                .productUrl("https://tiki.vn/a-p1.html")
                .alertThresholdPercent(BigDecimal.valueOf(5))
                .lastEffectivePrice(BigDecimal.valueOf(100_000))
                .active(true)
                .build();
        when(listings.findById(5L)).thenReturn(Optional.of(listing));
        when(listings.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private UpdateCompetitorRequest request(String url, Boolean active) {
        return new UpdateCompetitorRequest(null, "Shop", url, BigDecimal.TEN, active);
    }

    @Test
    void changingUrlForgetsTheOldPrice() {
        var response = service.update(1L, 5L, request("https://www.thegioididong.com/dtdd/x", null));

        assertNull(response.lastEffectivePrice());
        assertEquals("TGDD", listing.getPlatform());
        assertTrue(listing.getActive());
    }

    @Test
    void keepingUrlKeepsTheOldPrice() {
        service.update(1L, 5L, request("https://tiki.vn/a-p1.html", false));

        assertEquals(BigDecimal.valueOf(100_000), listing.getLastEffectivePrice());
        assertFalse(listing.getActive());
    }

    @Test
    void listingOfAnotherProductIsNotFound() {
        assertThrows(NoSuchElementException.class, () -> service.delete(2L, 5L));
        verify(listings, never()).delete(any());
    }
}
