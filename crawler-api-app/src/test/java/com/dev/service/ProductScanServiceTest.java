package com.dev.service;

import com.dev.domain.CompetitorListing;
import com.dev.domain.Product;
import com.dev.dto.PriceResultResponse;
import com.dev.dto.ProductScanReport;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.ProductRepository;
import com.dev.service.ShoppingSearchService.ShoppingSearchResponse;
import com.dev.service.ShoppingSearchService.SourceReport;
import com.dev.service.ShoppingSearchService.SourceStatus;
import com.dev.shopping.ItemCondition;
import com.dev.shopping.Offer;
import com.dev.shopping.OfferComparer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ProductScanServiceTest {

    private static final String SCHEMA = "schema_a";

    private final TenantExecutionService tenant = mock(TenantExecutionService.class);
    private final PriceMonitorLockService lock = mock(PriceMonitorLockService.class);
    private final ShoppingSearchService search = mock(ShoppingSearchService.class);
    private final PriceMonitorService monitor = mock(PriceMonitorService.class);
    private final PriceMonitorJobExecutor links = mock(PriceMonitorJobExecutor.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final CompetitorListingRepository listings = mock(CompetitorListingRepository.class);
    private final ProductScanService service =
            new ProductScanService(tenant, lock, search, monitor, links, products, listings);

    private final List<CompetitorListing> stored = new ArrayList<>();
    private Product product;
    private LocalDateTime clock = LocalDateTime.now();

    @BeforeEach
    void setUp() {
        product = Product.builder().id(1L).productName("iPhone 15 128GB").ownPrice(BigDecimal.valueOf(17_000_000)).build();
        when(products.findById(1L)).thenReturn(Optional.of(product));
        when(listings.findByProductId(1L)).thenAnswer(c -> List.copyOf(stored));
        when(listings.findByProductIdAndActiveTrue(1L))
                .thenAnswer(c -> stored.stream().filter(CompetitorListing::getActive).toList());
        when(listings.save(any())).thenAnswer(c -> {
            CompetitorListing l = c.getArgument(0);
            if (!stored.contains(l)) {
                l.setId((long) stored.size() + 100);
                stored.add(l);
            }
            return l;
        });
        when(listings.findById(any())).thenAnswer(c ->
                stored.stream().filter(l -> l.getId().equals(c.getArgument(0))).findFirst());
        when(lock.tryLock(anyString(), anyString(), any())).thenReturn("token");
        doAnswer(c -> ((Supplier<?>) c.getArgument(1)).get()).when(tenant).execute(anyString(), any(Supplier.class));
        doAnswer(c -> {
            ((Runnable) c.getArgument(1)).run();
            return null;
        }).when(tenant).execute(anyString(), any(Runnable.class));
        // Giống bản thật: lưu giá mới vào listing
        doAnswer(c -> {
            CompetitorListing l = c.getArgument(0);
            l.setLastEffectivePrice(((PriceResultResponse) c.getArgument(2)).effectivePrice());
            l.setLastCrawlStatus("SUCCESS");
            l.setLastCrawledAt(clock);
            return null;
        }).when(monitor).record(any(), any(), any(), anyBoolean());
    }

    @Test
    void oneScanSavesTheCheapestOfferOfEveryShop() {
        found(List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_500_000), offer("TIKI", "b", "iPhone 15 128GB", 16_000_000),
                offer("FPT", "c", "iPhone 15 128GB", 16_900_000)));

        ProductScanReport report = service.scan(SCHEMA, 1L);

        assertEquals(2, report.updated());
        assertEquals(List.of("TIKI", "FPT"), stored.stream().map(CompetitorListing::getPlatform).toList());
        assertEquals("https://shop.vn/b", stored.get(0).getProductUrl());
        assertTrue(stored.stream().allMatch(CompetitorListing::isAutoTracked));
        assertEquals("128GB · Máy mới", product.getComparedVersion());
        assertNotNull(product.getLastScannedAt());
        // Lần đầu không báo "rẻ hơn bạn" cho từng trang
        verify(monitor, times(2)).record(any(), eq(product), any(), eq(false));
    }

    @Test
    void severalVersionsAreNotGuessed() {
        product.setProductName("iPhone 15");
        List<Offer> offers = List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_000_000), offer("FPT", "b", "iPhone 15 256GB", 19_000_000));
        found(offers);

        assertTrue(service.scan(SCHEMA, 1L).chooseVersion());
        assertTrue(stored.isEmpty());

        product.setComparedVersion("256GB · Máy mới");
        found(offers);
        assertEquals(1, service.scan(SCHEMA, 1L).updated());
        assertEquals("https://shop.vn/b", stored.get(0).getProductUrl());
    }

    @Test
    void missingAndFailingShopsKeepTheirLastPrice() {
        found(List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_000_000), offer("FPT", "b", "iPhone 15 128GB", 17_000_000),
                offer("HACOM", "c", "iPhone 15 128GB", 17_100_000)));
        service.scan(SCHEMA, 1L);

        // FPT không còn bán, HACOM lỗi nên chỉ còn bản lưu cũ
        clock = clock.plusMinutes(10);
        Offer old = offer("HACOM", "c", "iPhone 15 128GB", 9_000_000);
        search(List.of(offer("TIKI", "a", "iPhone 15 128GB", 15_000_000), old),
                List.of(source("TIKI", SourceStatus.LIVE), source("FPT", SourceStatus.LIVE), source("HACOM", SourceStatus.STALE)));
        ProductScanReport report = service.scan(SCHEMA, 1L);

        assertEquals(List.of("HACOM"), report.failed());
        assertEquals("NOT_FOUND", listing("FPT").getLastCrawlStatus());
        assertEquals("FAILED", listing("HACOM").getLastCrawlStatus());
        assertEquals(BigDecimal.valueOf(17_100_000), listing("HACOM").getLastEffectivePrice());
        assertEquals(BigDecimal.valueOf(15_000_000), listing("TIKI").getLastEffectivePrice());
    }

    @Test
    void undercutIsReportedAgainOnlyWhenThePriceMoves() {
        product.setLastScannedAt(LocalDateTime.now().minusHours(1));
        found(List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_000_000)));
        service.scan(SCHEMA, 1L);
        found(List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_000_000)));
        service.scan(SCHEMA, 1L);

        ArgumentCaptor<Boolean> undercut = ArgumentCaptor.forClass(Boolean.class);
        verify(monitor, times(2)).record(any(), any(), any(), undercut.capture());
        assertEquals(List.of(true, false), undercut.getAllValues());
    }

    @Test
    void savedResultIsNotStoredTwice() {
        found(List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_000_000)));
        service.scan(SCHEMA, 1L);
        service.scan(SCHEMA, 1L); // cùng một kết quả tìm kiếm

        verify(monitor, times(1)).record(any(), any(), any(), anyBoolean());
    }

    @Test
    void pausedShopIsSkippedAndPastedLinkIsNotDuplicated() {
        stored.add(listing(5L, "TIKI", "https://shop.vn/a", true, false));
        stored.add(listing(6L, "GENERIC", "https://www.shop.vn/b?ref=1", false, true));
        found(List.of(offer("TIKI", "a", "iPhone 15 128GB", 16_000_000), offer("FPT", "b", "iPhone 15 128GB", 16_000_000)));

        service.scan(SCHEMA, 1L);

        assertEquals(2, stored.size());
        verify(monitor, never()).record(any(), any(), any(), anyBoolean());
        verify(links).execute(SCHEMA, 6L);
        verify(links, never()).execute(SCHEMA, 5L);
    }

    @Test
    void otherProductsAreReadFromPastedLinksOnly() {
        product.setProductName("Áo thun nam cotton");
        stored.add(listing(6L, "GENERIC", "https://shop.vn/ao", false, true));
        doThrow(new IllegalStateException("403")).when(links).execute(SCHEMA, 6L);

        ProductScanReport report = service.scan(SCHEMA, 1L);

        verifyNoInteractions(search);
        assertEquals(List.of("GENERIC"), report.failed());
        assertEquals("403", stored.get(0).getLastError());
    }

    @Test
    void secondScanAtTheSameTimeIsRefused() {
        when(lock.tryLock(anyString(), anyString(), any())).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> service.scan(SCHEMA, 1L));
        assertDoesNotThrow(() -> service.executeProduct(SCHEMA, 1L));
        verifyNoInteractions(search);
    }

    private CompetitorListing listing(String platform) {
        return stored.stream().filter(l -> l.getPlatform().equals(platform)).findFirst().orElseThrow();
    }

    private static CompetitorListing listing(Long id, String platform, String url, boolean auto, boolean active) {
        return CompetitorListing.builder().id(id).productId(1L).platform(platform).competitorName(platform)
                .productUrl(url).autoTracked(auto).active(active).build();
    }

    private void found(List<Offer> offers) {
        clock = clock.plusMinutes(10);
        search(offers, offers.stream().map(Offer::source).distinct().map(s -> source(s, SourceStatus.LIVE)).toList());
    }

    private void search(List<Offer> offers, List<SourceReport> sources) {
        when(search.search(anyString(), any(), any())).thenReturn(
                new ShoppingSearchResponse("", null, OfferComparer.compare(offers), List.of(), sources));
    }

    private SourceReport source(String code, SourceStatus status) {
        return new SourceReport(code, code, status, 1, 0, clock.atZone(ZoneId.systemDefault()).toInstant(), null);
    }

    private static Offer offer(String shop, String page, String name, long price) {
        Integer storage = name.contains("256") ? 256 : 128;
        return new Offer(shop, shop, name, "https://shop.vn/" + page, null, BigDecimal.valueOf(price), null, storage, null,
                null, null, false, null, ItemCondition.NEW, 4.8, 12, null, null, true, shop, true, true);
    }
}
