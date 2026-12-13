package com.cdms.inventory.product.controller;

import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.transaction.CannotCreateTransactionException;

import com.cdms.contract.product.ProductDto;
import com.cdms.inventory.product.exception.ProductNotFoundException;
import com.cdms.inventory.product.query.ProductQuery;
import com.cdms.inventory.product.service.ProductService;

@WebMvcTest(ProductController.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService service;

    private static final String BASE_URL =
            "/api/v1/Products";

    @Test
    void shouldReturnProducts() throws Exception {

        when(service.searchProducts(any(ProductQuery.class)))
                .thenReturn(List.of(createProduct()));

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productId").value(1001))
                .andExpect(jsonPath("$[0].sku").value("PHONE001"));
    }

    @Test
    void shouldCreateProduct() throws Exception {

        when(service.createProducts(any()))
                .thenReturn(List.of(createProduct()));

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("[" + validRequest() + "]")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value(true))
                .andExpect(jsonPath("$[0].productId").value(1001));
    }

    @Test
    void shouldRejectEmptyBatch() throws Exception {

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("[]")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidCreateRequest() throws Exception {

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        [{"sku": ""}]
                                        """)
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectNullBatchItem() throws Exception {

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("[null]")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldUpdateProduct() throws Exception {

        mockMvc.perform(
                        put(BASE_URL + "/1001")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validRequest())
                )
                .andExpect(status().isNoContent());

        verify(service).updateProduct(eq(1001), any());
    }

    @Test
    void shouldActivateProduct() throws Exception {

        mockMvc.perform(
                        put(BASE_URL + "/1001/activate")
                )
                .andExpect(status().isNoContent());

        verify(service).activateProduct(1001);
    }

    @Test
    void shouldDeactivateProduct() throws Exception {

        mockMvc.perform(
                        put(BASE_URL + "/1001/de-activate")
                )
                .andExpect(status().isNoContent());

        verify(service).deactivateProduct(1001);
    }

    @Test
    void shouldReturnProductByPartnerSku() throws Exception {

        when(service.getByPartnerSku("PARTNER001"))
                .thenReturn(createProduct());

        mockMvc.perform(
                        get(BASE_URL + "/PARTNER001")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(1001));
    }

    @Test
    void shouldReturnNotFound() throws Exception {

        when(service.getByPartnerSku("UNKNOWN"))
                .thenThrow(
                        new ProductNotFoundException("UNKNOWN")
                );

        mockMvc.perform(
                        get(BASE_URL + "/UNKNOWN")
                )
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void shouldRejectInvalidPagination() throws Exception {

        mockMvc.perform(
                        get(BASE_URL)
                                .param("PageIndex", "-1")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMalformedJson() throws Exception {

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("[{")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    private String validRequest() {

        return """
                {
                    "sku": "PHONE001",
                    "partnerSKU": "PARTNER001",
                    "productName": "iPhone 15",
                    "assetType": "Single",
                    "serialType": 1,
                    "isExpiryDate": false,
                    "color": "Black",
                    "unitCode": "PCS",
                    "unitName": "Piece",
                    "productUnits": [],
                    "categories": []
                }
                """;
    }

    private ProductDto createProduct() {

        return new ProductDto(
                1001,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                "Black",
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );
    }

    @Test
        void shouldReturn503WhenDatabaseIsUnavailable()
                throws Exception {

        when(service.searchProducts(any(ProductQuery.class)))
                .thenThrow(
                        new CannotCreateTransactionException(
                                "Database connection unavailable"
                        )
                );

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.detail").value(
                        "Database temporarily unavailable"
                ));
        }
}