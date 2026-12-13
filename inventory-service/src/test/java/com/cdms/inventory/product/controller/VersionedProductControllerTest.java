package com.cdms.inventory.product.controller;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cdms.contract
        .product.ProductDto;
import com.cdms.contract
        .product.VersionedProductDto;
import com.cdms.inventory.product.exception.ProductNotFoundException;
import com.cdms.inventory.product.service.ProductService;

@WebMvcTest(VersionedProductController.class)
class VersionedProductControllerTest {

    private static final String BASE_URL =
            "/internal/products/versioned";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService service;

    @Test
    void shouldReturnVersionedProducts() throws Exception {

        when(service.getVersionedProducts(0, 100))
                .thenReturn(List.of(createProduct()));

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[0].sourceVersion").value(4)
                )
                .andExpect(
                        jsonPath("$[0].product.productId").value(1)
                )
                .andExpect(
                        jsonPath("$[0].sourceUpdatedAt").exists()
                );
    }

    @Test
    void shouldReturnVersionedProductById()
            throws Exception {

        when(service.getVersionedProduct(1))
                .thenReturn(createProduct());

        mockMvc.perform(get(BASE_URL + "/1"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.sourceVersion").value(4)
                )
                .andExpect(
                        jsonPath("$.product.color").value("White")
                );
    }

    @Test
    void shouldReturnEmptyPage() throws Exception {

        when(service.getVersionedProducts(99, 100))
                .thenReturn(List.of());

        mockMvc.perform(
                        get(BASE_URL)
                                .param("PageIndex", "99")
                                .param("PageSize", "100")
                )
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void shouldReturnNotFound() throws Exception {

        when(service.getVersionedProduct(999))
                .thenThrow(
                        new ProductNotFoundException(999)
                );

        mockMvc.perform(get(BASE_URL + "/999"))
                .andExpect(status().isNotFound());
    }

    private VersionedProductDto createProduct() {

        ProductDto product = new ProductDto(
                1,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                "White",
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );

        return new VersionedProductDto(
                4L,
                Instant.parse("2026-12-13T08:24:37Z"),
                product
        );
    }
}