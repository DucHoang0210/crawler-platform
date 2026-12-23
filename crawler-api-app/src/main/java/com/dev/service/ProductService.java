package com.dev.service;

import com.dev.domain.CompetitorListing;
import com.dev.domain.Product;
import com.dev.dto.CreateProductRequest;
import com.dev.dto.ProductResponse;
import com.dev.dto.UpdateProductRequest;
import com.dev.repository.CompetitorListingRepository;
import com.dev.repository.ProductRepository;
import com.dev.shopping.ProductSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository
            productRepository;

    private final CompetitorListingRepository competitorListingRepository;

    @Cacheable(
            cacheNames = "products",
            key = "T(com.dev.context.TenantContext).getCurrentTenant()"
    )
    public List<ProductResponse> findAll() {
        System.out.println(
                ">>> QUERY PRODUCTS FROM DATABASE"
        );
        return productRepository
                .findAll()
                .stream()
                .map(
                        this::toResponse
                )
                .toList();
    }

    @CacheEvict(
            cacheNames = "products",
            key = "T(com.dev.context.TenantContext).getCurrentTenant()"
    )
    public ProductResponse create(
            CreateProductRequest request
    ) {

        String sku =
                request.sku()
                        .trim();


        if (
                productRepository
                        .existsBySkuIgnoreCase(
                                sku
                        )
        ) {

            throw new IllegalArgumentException(
                    "Product SKU already exists: "
                            + sku
            );
        }


        Product product =
                Product.builder()

                        .sku(
                                sku
                        )

                        .productName(
                                request.productName()
                                        .trim()
                        )

                        .ownPrice(
                                request.ownPrice()
                        )

                        .autoScan(!Boolean.FALSE.equals(request.autoScan()))
                        .itemCondition(request.itemCondition() == null ? "NEW" : request.itemCondition())
                        .comparedVersion(blankToNull(request.comparedVersion()))

                        .build();


        Product saved =
                productRepository.save(
                        product
                );


        return toResponse(
                saved
        );
    }


    public ProductResponse findById(
            Long id
    ) {

        Product product =
                productRepository
                        .findById(id)

                        .orElseThrow(() ->
                                new NoSuchElementException(
                                        "Product not found: "
                                                + id
                                )
                        );


        return toResponse(
                product
        );
    }


    private ProductResponse toResponse(
            Product product
    ) {

        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getProductName(),
                product.getOwnPrice(),
                product.isAutoScan(),
                ProductScanService.autoScanProblem(product.getProductName()),
                product.getItemCondition(),
                product.getComparedVersion(),
                product.getLastScannedAt(),
                product.getLastScanMessage()
        );
    }

    @CacheEvict(
            cacheNames = "products",
            key = "T(com.dev.context.TenantContext).getCurrentTenant()"
    )
    public ProductResponse update(
            Long id,
            UpdateProductRequest request
    ) {

        Product product =
                productRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new NoSuchElementException(
                                                "Product not found: " + id
                                        )
                        );


        String newName = request.productName.trim();
        String newCondition = request.itemCondition == null ? product.getItemCondition() : request.itemCondition;
        String newVersion = blankToNull(request.comparedVersion);
        boolean otherMachine = !newCondition.equals(product.getItemCondition())
                || !ProductSpec.parse(newName).equals(ProductSpec.parse(product.getProductName()));
        boolean otherVersion = newVersion != null && !newVersion.equals(product.getComparedVersion());

        product.setProductName(newName);
        product.setItemCondition(newCondition);
        if (request.autoScan != null) {
            product.setAutoScan(request.autoScan);
        }
        if (otherMachine || otherVersion) {
            restartTracking(product, newVersion);
        }

        product.setOwnPrice(
                request.ownPrice
        );


        Product saved =
                productRepository.save(
                        product
                );


        return toResponse(saved);
    }

    /** Giá đã lưu của các trang tự tìm là của máy khác, nên không đem ra so với giá mới. */
    private void restartTracking(Product product, String version) {
        product.setComparedVersion(version);
        product.setTrackingSince(LocalDateTime.now());
        product.setLastScannedAt(null);
        product.setLastScanMessage(null);
        competitorListingRepository.findByProductId(product.getId()).stream()
                .filter(CompetitorListing::isAutoTracked)
                .forEach(listing -> {
                    listing.forgetLastResult();
                    competitorListingRepository.save(listing);
                });
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    @CacheEvict(
            cacheNames = "products",
            key = "T(com.dev.context.TenantContext).getCurrentTenant()"
    )
    public void delete(
            Long id
    ) {

        if (!productRepository.existsById(id)) {
            throw new NoSuchElementException("Product not found: " + id);
        }

        productRepository.deleteById(
                id
        );
    }
}