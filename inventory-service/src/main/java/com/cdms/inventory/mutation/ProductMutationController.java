package com.cdms.inventory.mutation;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.contract.product.VersionedProductDto;
import com.cdms.inventory.product.service.ProductService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

@RestController
@Profile("dev")
@RequestMapping("/internal/products")
public class ProductMutationController {

    private final ProductService service;

    public ProductMutationController(
            ProductService service
    ) {
        this.service = service;
    }

    @PatchMapping("/{id}/mutation")
    public VersionedProductDto mutateProduct(

            @PathVariable("id")
            @Positive
            int productId,

            @Valid
            @RequestBody
            ProductMutationRequest request

    ) {

        return service.mutateProduct(
                productId,
                request.color(),
                request.productName(),
                request.isActive()
        );
    }
}