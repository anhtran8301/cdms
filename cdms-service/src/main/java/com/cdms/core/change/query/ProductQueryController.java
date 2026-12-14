package com.cdms.core.change.query;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductSnapshot;

@RestController
@RequestMapping("/api/v1")
public class ProductQueryController {

    private final ProductQueryService queryService;

    public ProductQueryController(
            ProductQueryService queryService
    ) {

        this.queryService = queryService;
    }

    @GetMapping("/products")
    public PageResponse<ProductSnapshot> getSnapshots(

            @RequestParam(defaultValue = "0")
            int pageIndex,

            @RequestParam(defaultValue = "20")
            int pageSize
    ) {

        return queryService.getSnapshots(
                new PageQuery(pageIndex, pageSize)
        );
    }

    @GetMapping("/products/{id}")
    public ProductSnapshot getSnapshot(
            @PathVariable int id
    ) {

        return queryService.getSnapshot(id);
    }

    @GetMapping("/products/{id}/changes")
    public PageResponse<ProductChange> getProductChanges(

            @PathVariable int id,

            @RequestParam(required = false)
            ChangeType changeType,

            @RequestParam(required = false)
            IngestionSource ingestionSource,

            @RequestParam(defaultValue = "0")
            int pageIndex,

            @RequestParam(defaultValue = "20")
            int pageSize
    ) {

        return queryService.getProductChanges(
                new ChangeHistoryQuery(
                        id,
                        changeType,
                        ingestionSource,
                        new PageQuery(
                                pageIndex,
                                pageSize
                        )
                )
        );
    }

    @GetMapping("/changes")
    public PageResponse<ProductChange> getChanges(

            @RequestParam(required = false)
            Integer productId,

            @RequestParam(required = false)
            ChangeType changeType,

            @RequestParam(required = false)
            IngestionSource ingestionSource,

            @RequestParam(defaultValue = "0")
            int pageIndex,

            @RequestParam(defaultValue = "20")
            int pageSize
    ) {

        return queryService.getChanges(
                new ChangeHistoryQuery(
                        productId,
                        changeType,
                        ingestionSource,
                        new PageQuery(
                                pageIndex,
                                pageSize
                        )
                )
        );
    }
}