package com.cdms.inventory.product.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.dto.UpdateProductRequest;
import com.cdms.inventory.product.exception.ProductNotFoundException;
import com.cdms.inventory.product.mapper.ProductMapper;
import com.cdms.inventory.product.repository.ProductRepository;

class ProductServiceTest {

    private ProductRepository repository;
    private ProductService service;

    private static final Instant CREATED_AT =
            Instant.parse("2026-12-13T09:00:00Z");

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    @BeforeEach
    void setUp() {

        repository = mock(ProductRepository.class);

        ProductMapper mapper = new ProductMapper();

        Clock clock = Clock.fixed(
                NOW,
                ZoneOffset.UTC
        );

        service = new ProductService(
                repository,
                mapper,
                clock
        );
    }

    @Test
    void shouldUpdateProductWhenContentChanges() {

        Product current = createProduct();

        when(repository.findByIdForUpdate(1001))
                .thenReturn(Optional.of(current));

        when(repository.update(any(Product.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        var result = service.updateProduct(
                1001,
                createUpdateRequest("White")
        );

        assertEquals("White", result.color());

        verify(repository).update(
                argThat(product ->
                        product.sourceVersion() == 2
                        && product.updatedAt().equals(NOW)
                )
        );
    }

    @Test
    void shouldSkipDatabaseUpdateWhenUnchanged() {

        Product current = createProduct();

        when(repository.findByIdForUpdate(1001))
                .thenReturn(Optional.of(current));

        var result = service.updateProduct(
                1001,
                createUpdateRequest("Black")
        );

        assertEquals("Black", result.color());

        verify(repository, never())
                .update(any(Product.class));
    }

    @Test
    void shouldDeactivateProduct() {

        when(repository.findByIdForUpdate(1001))
                .thenReturn(
                        Optional.of(createProduct())
                );

        when(repository.update(any(Product.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        var result = service.deactivateProduct(1001);

        assertFalse(result.isActive());

        verify(repository).update(
                argThat(product ->
                        product.sourceVersion() == 2)
        );
    }

    @Test
    void shouldSkipUpdateWhenAlreadyActive() {

        when(repository.findByIdForUpdate(1001))
                .thenReturn(
                        Optional.of(createProduct())
                );

        var result = service.activateProduct(1001);

        assertTrue(result.isActive());

        verify(repository, never())
                .update(any(Product.class));
    }

    @Test
    void shouldThrowWhenProductDoesNotExist() {

        when(repository.findByIdForUpdate(1001))
                .thenReturn(Optional.empty());

        assertThrows(
                ProductNotFoundException.class,
                () -> service.updateProduct(
                        1001,
                        createUpdateRequest("White")
                )
        );

        verify(repository, never())
                .update(any(Product.class));
    }

    @Test
    void shouldRejectInvalidPagination() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.getProducts(-1, 10)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.getProducts(0, 1001)
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldReturnVersionedProducts() {

        when(repository.findAll(0, 10))
                .thenReturn(List.of(createProduct()));

        var result = service.getVersionedProducts(0, 10);

        assertEquals(1, result.size());

        assertEquals(
                1L,
                result.getFirst().sourceVersion()
        );

        assertEquals(
                1001,
                result.getFirst().product().productId()
        );
    }

    private Product createProduct() {

        return new Product(
                1001,
                1,
                new ProductDetails(
                        "PHONE001",
                        "PARTNER001",
                        "iPhone 15",
                        "Single",
                        true,
                        false,
                        "Black",
                        null,
                        "Apple smartphone",
                        true,
                        List.of("PCS"),
                        List.of()
                ),
                CREATED_AT,
                CREATED_AT
        );
    }

    private UpdateProductRequest createUpdateRequest(
            String color
    ) {

        return new UpdateProductRequest(
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                1,
                false,
                color,
                null,
                "Apple smartphone",
                "PCS",
                "Piece",
                List.of(),
                List.of()
        );
    }

    @Test
void shouldMutateProductColor() {

    Product current = createProduct();

    when(repository.findByIdForUpdate(1001))
            .thenReturn(Optional.of(current));

    when(repository.update(any(Product.class)))
            .thenAnswer(invocation ->
                    invocation.getArgument(0));

    var result = service.mutateProduct(
            1001,
            "Red",
            null,
            null
    );

    assertEquals(2L, result.sourceVersion());
    assertEquals("Red", result.product().color());
    assertEquals("iPhone 15", result.product().productName());
    assertTrue(result.product().isActive());

    verify(repository).update(any(Product.class));
}

@Test
void shouldNotIncreaseVersionForIdenticalMutation() {

    Product current = createProduct();

    when(repository.findByIdForUpdate(1001))
            .thenReturn(Optional.of(current));

    var result = service.mutateProduct(
            1001,
            "Black",
            null,
            null
    );

    assertEquals(1L, result.sourceVersion());

    verify(repository, never())
            .update(any(Product.class));
}

@Test
void shouldIncreaseVersionWhenProductReverts() {

    Product original = createProduct();

    Product changed = original.update(
            original.details().withChanges(
                    "White", null, null
            ),
            NOW
    );

    when(repository.findByIdForUpdate(1001))
            .thenReturn(Optional.of(changed));

    when(repository.update(any(Product.class)))
            .thenAnswer(invocation ->
                    invocation.getArgument(0));

    var result = service.mutateProduct(
            1001,
            "Black",
            null,
            null
    );

    assertEquals(3L, result.sourceVersion());
    assertEquals("Black", result.product().color());
}
}