package com.cdms.core.ingestion.inventory;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api
        .Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test
        .web.client.MockRestServiceServer;
import static org.springframework.test.web.client
        .match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

class RestInventoryClientTest {

    private static final String BASE_URL =
            "http://localhost:8081";

    private static final String PRODUCTS_URL =
            BASE_URL + "/internal/products/versioned";

    private static final String PRODUCT_JSON = """
            {
                "sourceVersion": 6,
                "sourceUpdatedAt": "2026-12-13T09:21:33Z",
                "product": {
                    "productId": 1,
                    "sku": "PHONE001",
                    "partnerSKU": "PARTNER001",
                    "productName": "iPhone 15",
                    "assetType": "Single",
                    "hasSerial": true,
                    "hasExpiration": false,
                    "color": "White",
                    "size": null,
                    "description": null,
                    "isActive": true,
                    "units": ["PCS"],
                    "categories": []
                }
            }
            """;

    private MockRestServiceServer server;

    private InventoryClient client;

    @BeforeEach
    void setUp() {

        RestClient.Builder builder =
                RestClient.builder()
                        .baseUrl(BASE_URL);

        server = MockRestServiceServer
                .bindTo(builder)
                .build();

        client = new RestInventoryClient(
                builder.build()
        );
    }

    @AfterEach
    void verifyRequests() {

        server.verify();
    }

    @Test
    void shouldFetchVersionedProducts() {

        server.expect(requestTo(
                        PRODUCTS_URL
                                + "?PageIndex=0&PageSize=100"
                ))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "[" + PRODUCT_JSON + "]",
                        MediaType.APPLICATION_JSON
                ));

        var products = client.fetchProducts(
                0, 100
        );

        assertEquals(1, products.size());

        var product = products.getFirst();

        assertEquals(6L, product.sourceVersion());
        assertEquals(1, product.product().productId());
        assertEquals("White", product.product().color());
    }

    @Test
    void shouldSendCorrectPaginationParameters() {

        server.expect(requestTo(
                        PRODUCTS_URL
                                + "?PageIndex=3&PageSize=50"
                ))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "[]",
                        MediaType.APPLICATION_JSON
                ));

        assertTrue(
                client.fetchProducts(3, 50).isEmpty()
        );
    }

    @Test
    void shouldReturnEmptyListWhenNoProductsExist() {

        server.expect(requestTo(
                        PRODUCTS_URL
                                + "?PageIndex=12&PageSize=100"
                ))
                .andRespond(withSuccess(
                        "[]",
                        MediaType.APPLICATION_JSON
                ));

        assertTrue(
                client.fetchProducts(12, 100).isEmpty()
        );
    }

    @Test
    void shouldFetchSingleVersionedProduct() {

        server.expect(requestTo(
                        PRODUCTS_URL + "/1"
                ))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        PRODUCT_JSON,
                        MediaType.APPLICATION_JSON
                ));

        var result = client.fetchProduct(1);

        assertEquals(6L, result.sourceVersion());
        assertEquals(1, result.product().productId());
        assertEquals("PHONE001", result.product().sku());
    }

    @Test
    void shouldRejectInvalidPagination() {

        assertThrows(
                IllegalArgumentException.class,
                () -> client.fetchProducts(-1, 100)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> client.fetchProducts(0, 0)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> client.fetchProducts(0, 1001)
        );
    }

    @Test
    void shouldRejectInvalidProductId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> client.fetchProduct(0)
        );
    }

    @Test
    void shouldPropagateInventoryUnavailableError() {

        server.expect(requestTo(
                        PRODUCTS_URL
                                + "?PageIndex=0&PageSize=100"
                ))
                .andRespond(withStatus(
                        HttpStatus.SERVICE_UNAVAILABLE
                ));

        var exception = assertThrows(
                InventoryClientException.class,
                () -> client.fetchProducts(0, 100)
        );

        var cause = assertInstanceOf(
                RestClientResponseException.class,
                exception.getCause()
        );

        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                cause.getStatusCode()
        );
    }

    @Test
    void shouldPropagateProductNotFoundError() {

        server.expect(requestTo(
                        PRODUCTS_URL + "/999"
                ))
                .andRespond(withStatus(
                        HttpStatus.NOT_FOUND
                ));

        var exception = assertThrows(
                InventoryClientException.class,
                () -> client.fetchProduct(999)
        );

        var cause = assertInstanceOf(
                RestClientResponseException.class,
                exception.getCause()
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                cause.getStatusCode()
        );
    }

    @Test
    void shouldRejectEmptyResponseBody() {

        server.expect(requestTo(
                        PRODUCTS_URL
                                + "?PageIndex=0&PageSize=100"
                ))
                .andRespond(withSuccess(
                        "",
                        MediaType.APPLICATION_JSON
                ));

        assertThrows(
                InventoryClientException.class,
                () -> client.fetchProducts(0, 100)
        );
    }

    @Test
    void shouldRejectMalformedJsonResponse() {

        server.expect(requestTo(
                        PRODUCTS_URL
                                + "?PageIndex=0&PageSize=100"
                ))
                .andRespond(withSuccess(
                        "{invalid-json",
                        MediaType.APPLICATION_JSON
                ));

        assertThrows(
                InventoryClientException.class,
                () -> client.fetchProducts(0, 100)
        );
    }
}