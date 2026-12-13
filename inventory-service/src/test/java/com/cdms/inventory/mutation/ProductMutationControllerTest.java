package com.cdms.inventory.mutation;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.status;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.inventory.product.service.ProductService;

@WebMvcTest(ProductMutationController.class)
@ActiveProfiles("dev")
class ProductMutationControllerTest {

    private static final String URL =
            "/internal/products/1/mutation";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService service;

    @Test
    void shouldMutateProduct() throws Exception {

        when(service.mutateProduct(
                1, "Red", null, null
        )).thenReturn(createProduct());

        mockMvc.perform(
                patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"color":"Red"}
                                """)
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sourceVersion").value(5))
        .andExpect(jsonPath("$.product.color").value("Red"));

        verify(service).mutateProduct(
                1, "Red", null, null
        );
    }

    @Test
    void shouldRejectEmptyColor() throws Exception {

        mockMvc.perform(
                patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"color":""}
                                """)
        )
        .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidProductId() throws Exception {

        mockMvc.perform(
                patch("/internal/products/0/mutation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"color":"Red"}
                                """)
        )
        .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectOversizedColor() throws Exception {

        String color = "X".repeat(256);

        mockMvc.perform(
                patch(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"color\":\"" + color + "\"}"
                        )
        )
        .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    private VersionedProductDto createProduct() {

        return new VersionedProductDto(
                5L,
                Instant.parse("2026-12-13T09:21:22Z"),
                new ProductDto(
                        1,
                        "PHONE001",
                        "PARTNER001",
                        "iPhone 15",
                        "Single",
                        true,
                        false,
                        "Red",
                        null,
                        null,
                        true,
                        List.of("PCS"),
                        List.of()
                )
        );
    }
}