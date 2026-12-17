
package com.cdms.core.ingestion.webhook;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change
        .domain.IngestionSource;
import com.cdms.core.change
        .domain.ProductEvent;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.fasterxml.jackson.databind.ObjectMapper;

@WebMvcTest(ProductWebhookController.class)
@Import(WebhookExceptionHandler.class)
class ProductWebhookControllerTest {

    private static final String URL =
            "/api/v1/ingestion/webhook/products";

    private static final Instant NOW =
            Instant.parse("2026-12-17T05:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private InboxSubmissionService submissionService;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {

        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void shouldAcceptNewWebhookEvent() throws Exception {

        when(submissionService.submit(any()))
                .thenReturn(
                        new InboxSubmissionResult(
                                101L,
                                true,
                                InboxStatus.PENDING
                        )
                );

        send(request(13L, "Green"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.inboxId").value(101))
                .andExpect(jsonPath("$.newlyAccepted").value(true))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void shouldReturnExistingInboxIdForDuplicate()
            throws Exception {

        when(submissionService.submit(any()))
                .thenReturn(
                        new InboxSubmissionResult(
                                101L,
                                false,
                                InboxStatus.COMPLETED
                        )
                );

        send(request(13L, "Green"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.inboxId").value(101))
                .andExpect(jsonPath("$.newlyAccepted").value(false))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void shouldAcceptOlderVersionForLaterEvaluation()
            throws Exception {

        when(submissionService.submit(any()))
                .thenReturn(
                        new InboxSubmissionResult(
                                102L,
                                true,
                                InboxStatus.PENDING
                        )
                );

        send(request(12L, "Blue"))
                .andExpect(status().isAccepted());
    }

    @Test
    void shouldAcceptPotentialConflictForLaterEvaluation()
            throws Exception {

        when(submissionService.submit(any()))
                .thenReturn(
                        new InboxSubmissionResult(
                                103L,
                                true,
                                InboxStatus.PENDING
                        )
                );

        send(request(13L, "Red"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.inboxId").value(103));
    }

    @Test
    void shouldPreserveWebhookSourceAndPayload()
            throws Exception {

        var request = request(13L, "Green");

        when(submissionService.submit(any()))
                .thenReturn(
                        new InboxSubmissionResult(
                                101L,
                                true,
                                InboxStatus.PENDING
                        )
                );

        send(request)
                .andExpect(status().isAccepted());

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(submissionService)
                .submit(captor.capture());

        var event = captor.getValue();

        assertEquals(
                IngestionSource.WEBHOOK,
                event.source()
        );

        assertEquals(request, event.data());

        assertEquals(NOW, event.receivedAt());
    }

    @Test
    void shouldRejectMissingRequestFields()
            throws Exception {

        mockMvc.perform(
                        post(URL)
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content("{}")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(submissionService);
    }

    @Test
    void shouldRejectInvalidSourceVersion()
            throws Exception {

        send(request(0L, "Green"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(submissionService);
    }

    @Test
    void shouldRejectMalformedJson()
            throws Exception {

        mockMvc.perform(
                        post(URL)
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content("{invalid-json")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(submissionService);
    }

    @Test
    void shouldReturn503WhenDatabaseUnavailable()
            throws Exception {

        when(submissionService.submit(any()))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        send(request(13L, "Green"))
                .andExpect(
                        status().isServiceUnavailable()
                );
    }

    @Test
    void shouldReturn500ForUnexpectedFailure()
            throws Exception {

        when(submissionService.submit(any()))
                .thenThrow(
                        new IllegalStateException(
                                "Unexpected failure"
                        )
                );

        send(request(13L, "Green"))
                .andExpect(
                        status().isInternalServerError()
                );
    }

    private org.springframework.test.web.servlet.ResultActions send(
            VersionedProductDto request
    ) throws Exception {

        return mockMvc.perform(
                post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                objectMapper.writeValueAsString(
                                        request
                                )
                        )
        );
    }

    private VersionedProductDto request(
            long version,
            String color
    ) {

        return new VersionedProductDto(
                version,
                NOW,

                new ProductDto(
                        1,
                        "PHONE001",
                        "PARTNER001",
                        "iPhone 15",
                        "Single",
                        true,
                        false,
                        color,
                        null,
                        null,
                        true,
                        List.of("PCS"),
                        List.of()
                )
        );
    }
}
