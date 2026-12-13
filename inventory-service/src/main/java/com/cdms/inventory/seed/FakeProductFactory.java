package com.cdms.inventory.seed;

import java.util.List;
import java.util.Locale;
import java.util.Random;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.inventory.product.dto.CreateProductRequest;

import net.datafaker.Faker;

public class FakeProductFactory {

    private final Faker faker;
    private final Random random;

    public FakeProductFactory(long seed) {

        this.random = new Random(seed);

        this.faker = new Faker(
                Locale.ENGLISH,
                random
        );
    }

    public CreateProductRequest create(
            String dataset,
            int sequence
    ) {

        String sku = String.format(
                Locale.ROOT,
                "FAKE-%s-%06d",
                dataset,
                sequence
        );

        return new CreateProductRequest(
                sku,
                "PARTNER-" + sku,
                faker.commerce().productName(),
                "Single",
                random.nextBoolean() ? 1 : 2,
                random.nextBoolean(),
                faker.color().name(),
                null,
                faker.lorem().sentence(),
                "PCS",
                "Piece",
                List.of(),
                List.of(
                        new ProductCategoryDto(
                                "GENERAL",
                                "General Products"
                        )
                )
        );
    }
}