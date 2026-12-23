package com.dev.controller;

import com.dev.config.OpenApiConfig;
import com.dev.context.TenantContext;
import com.dev.dto.CreateProductRequest;
import com.dev.dto.CompetitorResponse;
import com.dev.dto.ProductResponse;
import com.dev.dto.UpdateProductRequest;
import com.dev.scheduler.MonitorTarget;
import com.dev.scheduler.PriceMonitorScheduler;
import com.dev.service.CompetitorService;
import com.dev.service.ProductService;
import com.dev.service.TenantExecutionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import java.util.List;

@RestController
@RequestMapping(
        "/api/v1/products"
)
@RequiredArgsConstructor
@SecurityRequirement(
        name = OpenApiConfig.BEARER_AUTH
)
public class ProductController {

    private final ProductService
            productService;

    private final CompetitorService
            competitorService;

    private final PriceMonitorScheduler
            priceMonitorScheduler;

    private final TenantExecutionService
            tenantExecutionService;


    @GetMapping
    public List<ProductResponse> findAll() {

        String schemaName =
                requireTenantSchema();


        return tenantExecutionService
                .execute(
                        schemaName,
                        productService::findAll
                );
    }


    @GetMapping("/{id}")
    public ProductResponse findById(
            @PathVariable Long id
    ) {

        String schemaName =
                requireTenantSchema();


        return tenantExecutionService
                .execute(
                        schemaName,
                        () ->
                                productService
                                        .findById(id)
                );
    }


    @PostMapping
    @ResponseStatus(
            HttpStatus.CREATED
    )
    public ProductResponse create(
            @Valid
            @RequestBody
            CreateProductRequest request
    ) {

        String schemaName =
                requireTenantSchema();


        return tenantExecutionService
                .execute(
                        schemaName,
                        () ->
                                productService
                                        .create(
                                                request
                                        )
                );
    }


    @PutMapping("/{id}")
    public ProductResponse update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateProductRequest request
    ) {

        return tenantExecutionService.execute(
                requireTenantSchema(),
                () -> productService.update(id, request)
        );
    }


    /**
     * Xóa sản phẩm kèm toàn bộ đối thủ, lịch sử giá và cảnh báo của nó.
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable Long id,
            @RequestAttribute("tenantId") String tenantId
    ) {

        // Lấy danh sách đối thủ trước khi xóa, để hủy lịch crawl của chúng
        List<Long> listingIds = tenantExecutionService.execute(
                requireTenantSchema(),
                () -> {
                    List<Long> ids = competitorService.findByProduct(id)
                            .stream()
                            .map(CompetitorResponse::id)
                            .toList();
                    productService.delete(id);
                    return ids;
                }
        );

        priceMonitorScheduler.cancel(tenantId, MonitorTarget.product(id));
        listingIds.forEach(listingId -> priceMonitorScheduler.cancel(tenantId, MonitorTarget.listing(listingId)));
    }


    private String requireTenantSchema() {

        String schemaName =
                TenantContext
                        .getCurrentTenant();


        if (
                schemaName == null
                        || schemaName.isBlank()
        ) {

            throw new IllegalStateException(
                    "Tenant schema is not available"
            );
        }


        return schemaName;
    }
}