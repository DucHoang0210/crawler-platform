package com.dev.controller;

import com.dev.context.TenantContext;
import com.dev.dto.CompetitorResponse;
import com.dev.dto.CreateCompetitorRequest;
import com.dev.dto.UpdateCompetitorRequest;
import com.dev.scheduler.MonitorTarget;
import com.dev.scheduler.PriceMonitorScheduler;

import com.dev.service.CompetitorService;
import com.dev.service.TenantExecutionService;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping(
        "/api/v1/products/{productId}/competitors"
)
@RequiredArgsConstructor
public class CompetitorController {

    private final CompetitorService
            competitorService;

    private final PriceMonitorScheduler
            priceMonitorScheduler;

    private final TenantExecutionService
            tenantExecutionService;


    @PostMapping
    @ResponseStatus(
            HttpStatus.CREATED
    )
    public CompetitorResponse create(
            @PathVariable
            Long productId,

            @Valid
            @RequestBody
            CreateCompetitorRequest request
    ) {

        String schemaName =
                TenantContext
                        .getCurrentTenant();


        return tenantExecutionService
                .execute(
                        schemaName,

                        () ->
                                competitorService
                                        .create(
                                                productId,
                                                request
                                        )
                );
    }


    @GetMapping
    public List<CompetitorResponse>
    findAll(
            @PathVariable
            Long productId
    ) {

        String schemaName =
                TenantContext
                        .getCurrentTenant();


        return tenantExecutionService
                .execute(
                        schemaName,

                        () ->
                                competitorService
                                        .findByProduct(
                                                productId
                                        )
                );
    }


    @PutMapping("/{id}")
    public CompetitorResponse update(
            @PathVariable Long productId,
            @PathVariable Long id,
            @Valid @RequestBody UpdateCompetitorRequest request
    ) {

        return tenantExecutionService.execute(
                TenantContext.getCurrentTenant(),
                () -> competitorService.update(productId, id, request)
        );
    }


    /**
     * Xóa đối thủ kèm lịch sử giá, cảnh báo và lịch crawl của nó.
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable Long productId,
            @PathVariable Long id,
            @RequestAttribute("tenantId") String tenantId
    ) {

        tenantExecutionService.execute(
                TenantContext.getCurrentTenant(),
                () -> {
                    competitorService.delete(productId, id);
                    return null;
                }
        );

        priceMonitorScheduler.cancel(tenantId, MonitorTarget.listing(id));
    }
}
