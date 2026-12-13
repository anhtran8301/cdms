package com.cdms.inventory.product.mapper;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.dto.CreateProductRequest;
import com.cdms.inventory.product.dto.UpdateProductRequest;
import com.cdms.inventory.product.dto.ProductUnitRequest;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Comparator;
import java.util.stream.Stream;

@Component
public class ProductMapper {

    public ProductDetails toDetails(
            CreateProductRequest request
    ) {

        return new ProductDetails(
                request.sku(),
                resolvePartnerSku(
                        request.sku(),
                        request.partnerSKU()
                ),
                request.productName(),
                resolveAssetType(request.assetType()),
                Integer.valueOf(1).equals(
                        request.serialType()
                ),
                Boolean.TRUE.equals(
                        request.isExpiryDate()
                ),
                request.color(),
                request.size(),
                request.description(),
                true,
                resolveUnits(
                        request.unitCode(),
                        request.productUnits()
                ),
                normalizeCategories(request.categories())
        );
    }

    public ProductDetails toDetails(
            UpdateProductRequest request,
            Product currentProduct
    ) {

        return new ProductDetails(
                request.sku(),
                resolvePartnerSku(
                        request.sku(),
                        request.partnerSKU()
                ),
                request.productName(),
                resolveAssetType(request.assetType()),
                Integer.valueOf(1).equals(
                        request.serialType()
                ),
                Boolean.TRUE.equals(
                        request.isExpiryDate()
                ),
                request.color(),
                request.size(),
                request.description(),
                currentProduct.details().isActive(),
                resolveUnits(
                        request.unitCode(),
                        request.productUnits()
                ),
                normalizeCategories(request.categories())
        );
    }

    public ProductDto toDto(Product product) {

        ProductDetails details = product.details();

        return new ProductDto(
                product.productId(),
                details.sku(),
                details.partnerSKU(),
                details.productName(),
                details.assetType(),
                details.hasSerial(),
                details.hasExpiration(),
                details.color(),
                details.size(),
                details.description(),
                details.isActive(),
                details.units(),
                details.categories()
        );
    }

    public VersionedProductDto toVersionedDto(
            Product product
    ) {

        return new VersionedProductDto(
                product.sourceVersion(),
                product.updatedAt(),
                toDto(product)
        );
    }

    private String resolvePartnerSku(
            String sku,
            String partnerSku
    ) {

        return partnerSku == null || partnerSku.isBlank()
                ? sku
                : partnerSku;
    }

    private String resolveAssetType(String assetType) {

        return assetType == null || assetType.isBlank()
                ? "Single"
                : assetType;
    }

    private List<String> resolveUnits(
            String baseUnitCode,
            List<ProductUnitRequest> productUnits
    ) {

        return Stream.concat(
                        Stream.of(baseUnitCode),
                        productUnits.stream()
                                .map(ProductUnitRequest::unitCode)
                )
                .filter(Objects::nonNull)
                .filter(unit -> !unit.isBlank())
                .distinct()
                .sorted()
                .toList();
    }

    private List<ProductCategoryDto> normalizeCategories(
            List<ProductCategoryDto> categories
    ) {

        Comparator<String> stringComparator =
                Comparator.nullsFirst(
                        Comparator.naturalOrder()
                );

        return categories.stream()
                .sorted(
                        Comparator.comparing(
                                ProductCategoryDto::categoryCode,
                                stringComparator
                        ).thenComparing(
                                ProductCategoryDto::categoryName,
                                stringComparator
                        )
                )
                .toList();
    }
}