package com.cdms.inventory.product.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.dto.CreateProductRequest;
import com.cdms.inventory.product.dto.UpdateProductRequest;
import com.cdms.inventory.product.exception.ProductNotFoundException;
import com.cdms.inventory.product.mapper.ProductMapper;
import com.cdms.inventory.product.query.ProductQuery;
import com.cdms.inventory.product.repository.ProductRepository;

@Service
public class ProductService {

    private static final int MAX_PAGE_SIZE = 1000;
    private static final int MAX_CREATE_BATCH_SIZE = 1000;

    private final ProductRepository repository;
    private final ProductMapper mapper;
    private final Clock clock;

    public ProductService(
            ProductRepository repository,
            ProductMapper mapper,
            Clock clock
    ) {
        this.repository = repository;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public List<ProductDto> createProducts(
            List<CreateProductRequest> requests
    ) {

        if (requests == null
                || requests.isEmpty()
                || requests.size() > MAX_CREATE_BATCH_SIZE) {

            throw new IllegalArgumentException(
                    "Invalid product batch size"
            );
        }

        Instant now = Instant.now(clock);

        return requests.stream()
                .map(mapper::toDetails)
                .map(details -> repository.insert(details, now))
                .map(mapper::toDto)
                .toList();
    }

    @Transactional
    public ProductDto updateProduct(
            int productId,
            UpdateProductRequest request
    ) {

        Product current = findAndLock(productId);

        ProductDetails newDetails =
                mapper.toDetails(request, current);

        Product updated = current.update(
                newDetails,
                Instant.now(clock)
        );

        return mapper.toDto(
                persistIfChanged(current, updated)
        );
    }

    @Transactional
    public ProductDto activateProduct(int productId) {

        Product current = findAndLock(productId);

        Product updated = current.activate(
                Instant.now(clock)
        );

        return mapper.toDto(
                persistIfChanged(current, updated)
        );
    }

    @Transactional
    public ProductDto deactivateProduct(int productId) {

        Product current = findAndLock(productId);

        Product updated = current.deactivate(
                Instant.now(clock)
        );

        return mapper.toDto(
                persistIfChanged(current, updated)
        );
    }

    @Transactional(readOnly = true)
    public ProductDto getProduct(int productId) {

        return repository.findById(productId)
                .map(mapper::toDto)
                .orElseThrow(
                        () -> new ProductNotFoundException(
                                productId
                        )
                );
    }

    @Transactional(readOnly = true)
    public ProductDto getByPartnerSku(String partnerSku) {

        return repository.findByPartnerSku(partnerSku)
                .map(mapper::toDto)
                .orElseThrow(
                        () -> new ProductNotFoundException(
                                partnerSku
                        )
                );
    }

    @Transactional(readOnly = true)
    public List<ProductDto> getProducts(
            int pageIndex,
            int pageSize
    ) {

        validatePagination(pageIndex, pageSize);

        return repository.findAll(pageIndex, pageSize)
                .stream()
                .map(mapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VersionedProductDto> getVersionedProducts(
            int pageIndex,
            int pageSize
    ) {

        validatePagination(pageIndex, pageSize);

        return repository.findAll(pageIndex, pageSize)
                .stream()
                .map(mapper::toVersionedDto)
                .toList();
    }

    @Transactional(readOnly = true)
        public VersionedProductDto getVersionedProduct(
                int productId
        ) {

        return repository.findById(productId)
                .map(mapper::toVersionedDto)
                .orElseThrow(
                        () -> new ProductNotFoundException(
                                productId
                        )
                );
        }

    @Transactional(readOnly = true)
    public long countProducts() {
        return repository.count();
    }

    private Product findAndLock(int productId) {

        return repository.findByIdForUpdate(productId)
                .orElseThrow(
                        () -> new ProductNotFoundException(
                                productId
                        )
                );
    }

    private Product persistIfChanged(
            Product current,
            Product updated
    ) {

        if (current == updated) {
            return current;
        }

        return repository.update(updated);
    }

    private void validatePagination(
            int pageIndex,
            int pageSize
    ) {

        if (pageIndex < 0
                || pageSize <= 0
                || pageSize > MAX_PAGE_SIZE) {

            throw new IllegalArgumentException(
                    "Invalid pagination parameters"
            );
        }
    }

    @Transactional(readOnly = true)
        public List<ProductDto> searchProducts(
                ProductQuery query
        ) {

        return repository.search(query)
                .stream()
                .map(mapper::toDto)
                .toList();
        }

        @Transactional
        public VersionedProductDto mutateProduct(
                int productId,
                String color,
                String productName,
                Boolean isActive
        ) {

        Product current = findAndLock(productId);

        ProductDetails newDetails =
                current.details().withChanges(
                        color,
                        productName,
                        isActive
                );

        Product updated = current.update(
                newDetails,
                Instant.now(clock)
        );

        Product saved = persistIfChanged(
                current,
                updated
        );

        return mapper.toVersionedDto(saved);
}
}