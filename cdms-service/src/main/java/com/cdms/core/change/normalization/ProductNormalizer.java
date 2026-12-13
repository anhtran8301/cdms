package com.cdms.core.change.normalization;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.contract.product.ProductDto;

@Component
public class ProductNormalizer {

    private static final Comparator<String> NULLABLE_STRING_ORDER =
            Comparator.nullsFirst(
                    Comparator.naturalOrder()
            );

    private static final Comparator<ProductCategoryDto> CATEGORY_ORDER =
            Comparator.nullsFirst(
                    Comparator
                            .comparing(
                                    ProductCategoryDto::categoryCode,
                                    NULLABLE_STRING_ORDER
                            )
                            .thenComparing(
                                    ProductCategoryDto::categoryName,
                                    NULLABLE_STRING_ORDER
                            )
            );

    public ProductDto normalize(ProductDto product) {

        Objects.requireNonNull(product);

        return new ProductDto(
                product.productId(),
                product.sku(),
                product.partnerSKU(),
                product.productName(),
                product.assetType(),
                product.hasSerial(),
                product.hasExpiration(),
                product.color(),
                product.size(),
                product.description(),
                product.isActive(),
                normalizeUnits(product.units()),
                normalizeCategories(product.categories())
        );
    }

    private List<String> normalizeUnits(
            List<String> units
    ) {

        if (units == null) {
            return null;
        }

        return units.stream()
                .sorted(NULLABLE_STRING_ORDER)
                .toList();
    }

    private List<ProductCategoryDto> normalizeCategories(
            List<ProductCategoryDto> categories
    ) {

        if (categories == null) {
            return null;
        }

        return categories.stream()
                .sorted(CATEGORY_ORDER)
                .toList();
    }
}