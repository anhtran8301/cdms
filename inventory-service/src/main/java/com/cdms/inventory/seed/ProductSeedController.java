package com.cdms.inventory.seed;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@Profile("dev")
@RequestMapping("/internal/seed/products")
public class ProductSeedController {

    private final ProductSeedService service;

    public ProductSeedController(
            ProductSeedService service
    ) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ProductSeedResult> generate(

            @Valid
            @RequestBody
            ProductSeedRequest request

    ) {

        return ResponseEntity.ok(
                service.generate(request)
        );
    }
}