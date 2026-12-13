package com.cdms.inventory.product.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.contract.product.VersionedProductDto;
import com.cdms.inventory.product.service.ProductService;

import jakarta.validation.constraints.Positive;

@RestController
@RequestMapping("/internal/products/versioned")
public class VersionedProductController {

    private final ProductService service;

    public VersionedProductController(
            ProductService service
    ) {
        this.service = service;
    }

    @GetMapping
    public List<VersionedProductDto> getProducts(

            @RequestParam(
                    name = "PageIndex",
                    defaultValue = "0"
            )
            int pageIndex,

            @RequestParam(
                    name = "PageSize",
                    defaultValue = "100"
            )
            int pageSize

    ) {

        return service.getVersionedProducts(
                pageIndex,
                pageSize
        );
    }

    @GetMapping("/{id}")
    public VersionedProductDto getProduct(

            @PathVariable("id")
            @Positive
            int productId

    ) {

        return service.getVersionedProduct(
                productId
        );
    }
}