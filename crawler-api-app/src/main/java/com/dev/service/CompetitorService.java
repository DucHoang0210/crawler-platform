package com.dev.service;

import com.dev.engine.PlatformDetector;

import com.dev.domain.CompetitorListing;
import com.dev.dto.CompetitorResponse;
import com.dev.dto.CreateCompetitorRequest;
import com.dev.dto.UpdateCompetitorRequest;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class CompetitorService {

    private final ProductRepository
            productRepository;

    private final CompetitorListingRepository
            competitorListingRepository;


    // =========================================================
    // CREATE COMPETITOR LISTING
    // =========================================================

    public CompetitorResponse create(
            Long productId,
            CreateCompetitorRequest request
    ) {

        // -----------------------------------------------------
        // 1. Kiểm tra product của mình có tồn tại không
        // -----------------------------------------------------

        if (
                !productRepository
                        .existsById(
                                productId
                        )
        ) {

            throw new NoSuchElementException(
                    "Product not found: "
                            + productId
            );
        }


        // -----------------------------------------------------
        // 2. Tạo competitor listing
        // -----------------------------------------------------

        CompetitorListing listing =
                CompetitorListing
                        .builder()

                        .productId(
                                productId
                        )

                        .platform(
                                // Trống hoặc AUTO: tự nhận diện sàn từ URL (TIKI, TGDD, ..., GENERIC)
                                PlatformDetector.resolve(
                                        request.platform(),
                                        request.productUrl()
                                )
                        )

                        .competitorName(
                                request
                                        .competitorName()
                                        .trim()
                        )

                        .productUrl(
                                request
                                        .productUrl()
                                        .trim()
                        )

                        .alertThresholdPercent(
                                request
                                        .alertThresholdPercent()
                        )

                        .active(
                                true
                        )

                        .build();


        // -----------------------------------------------------
        // 3. Save
        // -----------------------------------------------------

        CompetitorListing saved =
                competitorListingRepository
                        .save(
                                listing
                        );


        // -----------------------------------------------------
        // 4. Response
        // -----------------------------------------------------

        return toResponse(
                saved
        );
    }


    // =========================================================
    // GET COMPETITORS BY PRODUCT
    // =========================================================

    public List<CompetitorResponse>
    findByProduct(
            Long productId
    ) {

        if (
                !productRepository
                        .existsById(
                                productId
                        )
        ) {

            throw new NoSuchElementException(
                    "Product not found: "
                            + productId
            );
        }


        return competitorListingRepository
                .findByProductId(
                        productId
                )

                .stream()

                .map(
                        this::toResponse
                )

                .toList();
    }


    // =========================================================
    // FIND ONE
    // =========================================================

    public CompetitorResponse findById(
            Long id
    ) {

        CompetitorListing listing =
                competitorListingRepository
                        .findById(id)

                        .orElseThrow(() ->
                                new NoSuchElementException(
                                        "Competitor listing not found: "
                                                + id
                                )
                        );


        return toResponse(
                listing
        );
    }


    // =========================================================
    // UPDATE
    // =========================================================

    public CompetitorResponse update(
            Long productId,
            Long id,
            UpdateCompetitorRequest request
    ) {

        CompetitorListing listing = requireListing(productId, id);
        String newUrl = request.productUrl().trim();

        if (!newUrl.equals(listing.getProductUrl())) {
            // Link mới là trang khác: giá cũ không còn để so sánh,
            // nếu giữ lại lần crawl tới sẽ báo giảm/tăng giá sai.
            listing.setExternalProductId(null);
            listing.setSellerName(null);
            listing.forgetLastResult();
        }

        listing.setProductUrl(newUrl);
        listing.setPlatform(PlatformDetector.resolve(request.platform(), newUrl));
        listing.setCompetitorName(request.competitorName().trim());
        listing.setAlertThresholdPercent(request.alertThresholdPercent());

        if (request.active() != null) {
            listing.setActive(request.active());
        }

        return toResponse(competitorListingRepository.save(listing));
    }


    // =========================================================
    // DELETE
    // =========================================================

    public void delete(Long productId, Long id) {

        competitorListingRepository.delete(requireListing(productId, id));
    }

    private CompetitorListing requireListing(Long productId, Long id) {

        return competitorListingRepository
                .findById(id)
                .filter(listing -> productId.equals(listing.getProductId()))
                .orElseThrow(() -> new NoSuchElementException("Competitor listing not found: " + id));
    }


    // =========================================================
    // ENTITY -> RESPONSE
    // =========================================================

    private CompetitorResponse toResponse(
            CompetitorListing listing
    ) {

        return new CompetitorResponse(

                listing.getId(),

                listing.getProductId(),

                listing.getPlatform(),

                listing.getCompetitorName(),

                listing.getProductUrl(),

                listing.getAlertThresholdPercent(),

                listing.getLastEffectivePrice(),

                listing.getActive(),
                listing.isAutoTracked(),
                listing.getOfferName(),
                listing.getImageUrl(),
                listing.getLastInStock(),
                listing.getRating(),
                listing.getReviewCount(),
                listing.getSoldCount(),
                listing.getLastCrawledAt(),
                listing.getLastCrawlStatus(),
                listing.getLastError()
        );
    }
}