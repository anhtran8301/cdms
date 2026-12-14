package com.cdms.core.ingestion.webhook;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.status;

import com.cdms.core.change
        .application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;

@WebMvcTest(ProductWebhookController.class)
@Import({
        WebhookExceptionHandler.class,
        ProductWebhookControllerTest.TestClockConfig.class
})
class ProductWebhookControllerTest {

    private static final String URL =
            "/api/v1/ingestion/webhook/products";

    private static final Instant NOW =
            Instant.parse("2026-12-14T03:45:00Z");

    private static final String REQUEST = """
            {
                "sourceVersion": 10,
                "sourceUpdatedAt": "2026-12-14T03:43:40Z",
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

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductProcessingService processingService;

    @TestConfiguration(proxyBeanMethods = false)
    static class TestClockConfig {

        @Bean
        Clock clock() {

            return Clock.fixed(
                    NOW,
                    ZoneOffset.UTC
            );
        }
    }

    @ParameterizedTest
    @EnumSource(
            value = ProcessingResult.class,
            names = {
                    "NEW",
                    "UPDATED",
                    "DUPLICATE",
                    "STALE",
                    "NO_CHANGE"
            }
    )
    void shouldReturnOkForSuccessfulOutcome(
            ProcessingResult result
    ) throws Exception {

        long currentVersion =
                result == ProcessingResult.STALE
                        ? 11L : 10L;

        Long previousVersion = switch (result) {
            case NEW -> null;
            case UPDATED, NO_CHANGE -> 9L;
            case STALE -> 11L;
            default -> 10L;
        };

        var outcome = new ProcessingOutcome(
                1,
                10,
                previousVersion,
                currentVersion,
                result
        );

        when(processingService.process(any()))
                .thenReturn(outcome);

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(1))
                .andExpect(jsonPath("$.incomingVersion").value(10))
                .andExpect(jsonPath("$.currentVersion")
                        .value((int) currentVersion))
                .andExpect(jsonPath("$.result")
                        .value(result.name()));
    }

    @Test
    void shouldCreateWebhookProductEvent()
            throws Exception {

        when(processingService.process(any()))
                .thenReturn(new ProcessingOutcome(
                        1, 10, null, 10,
                        ProcessingResult.NEW
                ));

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isOk());

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(processingService)
                .process(captor.capture());

        ProductEvent event = captor.getValue();

        assertEquals(
                IngestionSource.WEBHOOK,
                event.source()
        );

        assertEquals(1, event.productId());
        assertEquals(10L, event.sourceVersion());
        assertEquals(NOW, event.receivedAt());

        assertEquals(
                "White",
                event.data().product().color()
        );
    }

    @Test
    void shouldReturnConflictForConflictingEvent()
            throws Exception {

        when(processingService.process(any()))
                .thenReturn(new ProcessingOutcome(
                        1, 10, 10L, 10,
                        ProcessingResult.CONFLICT
                ));

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.result")
                        .value("CONFLICT"));
    }

    @Test
    void shouldRejectMissingSourceVersion()
            throws Exception {

        String invalid = REQUEST.replace(
                "\"sourceVersion\": 10",
                "\"sourceVersion\": null"
        );

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldRejectInvalidProductId()
            throws Exception {

        String invalid = REQUEST.replace(
                "\"productId\": 1",
                "\"productId\": 0"
        );

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldRejectMissingProduct()
            throws Exception {

        String invalid = """
                {
                    "sourceVersion": 10,
                    "sourceUpdatedAt":
                        "2026-12-14T03:43:40Z",
                    "product": null
                }
                """;

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldRejectMalformedJson()
            throws Exception {

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldReturnServiceUnavailableWhenDatabaseFails()
            throws Exception {

        when(processingService.process(any()))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void shouldReturnServiceUnavailableWhenLockFails()
            throws Exception {

        when(processingService.process(any()))
                .thenThrow(
                        new CannotAcquireLockException(
                                "Lock timeout"
                        )
                );

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void shouldReturnInternalServerErrorForUnexpectedFailure()
            throws Exception {

        when(processingService.process(any()))
                .thenThrow(
                        new IllegalStateException(
                                "Unexpected failure"
                        )
                );

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500));
    }
}