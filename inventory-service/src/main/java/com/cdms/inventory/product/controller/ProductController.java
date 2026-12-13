package com.cdms.inventory.product.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.contract.product.ProductDto;
import com.cdms.inventory.product.dto.CreateProductRequest;
import com.cdms.inventory.product.dto.CreateProductResponseDto;
import com.cdms.inventory.product.dto.UpdateProductRequest;
import com.cdms.inventory.product.query.ProductQuery;
import com.cdms.inventory.product.service.ProductService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/v1/Products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<List<CreateProductResponseDto>>
    createProducts(

            @RequestBody
            @NotEmpty
            @Size(max = 1000)
            List<@NotNull @Valid CreateProductRequest> requests

    ) {

        List<CreateProductResponseDto> response =
                service.createProducts(requests)
                        .stream()
                        .map(product ->
                                new CreateProductResponseDto(
                                        product.productId(),
                                        product.sku(),
                                        product.partnerSKU(),
                                        List.of(),
                                        List.of(),
                                        true
                                )
                        )
                        .toList();

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<List<ProductDto>> getProducts(

            @RequestParam(
                    name = "Keyword",
                    required = false
            )
            String keyword,

            @RequestParam(
                    name = "PartnerSKUs",
                    required = false
            )
            List<String> partnerSkus,

            @RequestParam(
                    name = "SKUs",
                    required = false
            )
            List<String> skus,

            @RequestParam(
                    name = "PageIndex",
                    defaultValue = "0"
            )
            int pageIndex,

            @RequestParam(
                    name = "PageSize",
                    defaultValue = "10"
            )
            int pageSize

    ) {

        ProductQuery query = new ProductQuery(
                keyword,
                partnerSkus,
                skus,
                pageIndex,
                pageSize
        );

        return ResponseEntity.ok(
                service.searchProducts(query)
        );
    }

    @GetMapping("/{partnerSKU}")
    public ResponseEntity<ProductDto> getByPartnerSku(

            @PathVariable("partnerSKU")
            String partnerSku

    ) {

        return ResponseEntity.ok(
                service.getByPartnerSku(partnerSku)
        );
    }

    @PutMapping("/{id}")
    public ResponseEntity<Void> updateProduct(

            @PathVariable("id")
            @Positive int productId,

            @Valid
            @RequestBody
            UpdateProductRequest request

    ) {

        service.updateProduct(productId, request);

        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/activate")
    public ResponseEntity<Void> activateProduct(

            @PathVariable("id")
            @Positive int productId

    ) {

        service.activateProduct(productId);

        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/de-activate")
    public ResponseEntity<Void> deactivateProduct(

            @PathVariable("id")
            @Positive int productId

    ) {

        service.deactivateProduct(productId);

        return ResponseEntity.noContent().build();
    }
}