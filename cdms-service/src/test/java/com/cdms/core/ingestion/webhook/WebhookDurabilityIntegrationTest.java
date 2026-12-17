
package com.cdms.core.ingestion.webhook;

import java.time.Instant;
import java.util.List;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.cdms.core.inbox
        .application.InboxProcessingCoordinator;
import com.cdms.core.inbox
        .domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.inbox.persistence.InboxRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
class WebhookDurabilityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final String URL =
            "/api/v1/ingestion/webhook/products";

    private static final Instant NOW =
            Instant.parse("2026-12-17T05:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InboxRepository inboxRepository;

    @Autowired
    private InboxProcessingCoordinator coordinator;

    @Autowired
    private ProductSnapshotRepository snapshots;

    @Autowired
    private ProductChangeRepository changes;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() throws Exception {

        assertTrue(postgres.isRunning());

        try (var connection = dataSource.getConnection()) {

            assertEquals(
                    postgres.getJdbcUrl(),
                    connection.getMetaData().getURL(),
                    "Refusing to modify non-test database"
            );
        }

        jdbcClient.sql("""
                TRUNCATE TABLE
                    product_event_inbox,
                    product_changes,
                    product_snapshots
                RESTART IDENTITY
                """).update();
    }

    // IT01
    @Test
    void shouldDurablyAcceptWebhookWithoutProcessing()
            throws Exception {

        var result = submit(1L, "White");

        assertTrue(result.newlyAccepted());

        assertEquals(
                InboxStatus.PENDING,
                result.status()
        );

        var stored = inboxRepository
                .findById(result.inboxId())
                .orElseThrow();

        assertEquals(InboxStatus.PENDING, stored.status());

        assertEquals(1L, inboxRepository.count());
        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());
    }

    // IT02
    @Test
    void shouldDeduplicateIdenticalWebhookSubmissions()
            throws Exception {

        var first = submit(1L, "White");
        var second = submit(1L, "White");

        assertTrue(first.newlyAccepted());
        assertFalse(second.newlyAccepted());

        assertEquals(
                first.inboxId(),
                second.inboxId()
        );

        assertEquals(1L, inboxRepository.count());
        assertEquals(0L, changes.count());
    }

    // IT03
    @Test
    void shouldProcessAcceptedWebhookEvent()
            throws Exception {

        var result = submit(1L, "White");

        process(
                result.inboxId(),
                ProcessingResult.NEW
        );

        var snapshot = snapshots
                .findById(1)
                .orElseThrow();

        assertEquals(1L, snapshot.sourceVersion());
        assertEquals("White", snapshot.product().color());

        assertEquals(1L, changes.count());
    }

    // IT04
    @Test
    void shouldResolveConflictDuringProcessing()
            throws Exception {

        var first = submit(1L, "White");

        process(first.inboxId(), ProcessingResult.NEW);

        var conflict = submit(1L, "Red");

        assertTrue(conflict.newlyAccepted());

        assertNotEquals(
                first.inboxId(),
                conflict.inboxId()
        );

        process(
                conflict.inboxId(),
                ProcessingResult.CONFLICT
        );

        assertEquals(
                "White",
                snapshots.findById(1)
                        .orElseThrow()
                        .product()
                        .color()
        );

        assertEquals(1L, changes.count());
    }

    // IT05
    @Test
    void shouldResolveStaleEventDuringProcessing()
            throws Exception {

        var latest = submit(2L, "Blue");

        process(latest.inboxId(), ProcessingResult.NEW);

        var stale = submit(1L, "Red");

        process(
                stale.inboxId(),
                ProcessingResult.STALE
        );

        assertEquals(
                2L,
                snapshots.findById(1)
                        .orElseThrow()
                        .sourceVersion()
        );

        assertEquals(1L, changes.count());
    }

    // IT06
    @Test
    void shouldReturnCompletedInboxForDuplicateWebhook()
            throws Exception {

        var first = submit(1L, "White");

        process(first.inboxId(), ProcessingResult.NEW);

        var duplicate = submit(1L, "White");

        assertFalse(duplicate.newlyAccepted());

        assertEquals(
                first.inboxId(),
                duplicate.inboxId()
        );

        assertEquals(
                InboxStatus.COMPLETED,
                duplicate.status()
        );

        assertTrue(coordinator.processNext().isEmpty());

        assertEquals(1L, inboxRepository.count());
        assertEquals(1L, snapshots.count());
        assertEquals(1L, changes.count());
    }

    private InboxSubmissionResult submit(
            long version,
            String color
    ) throws Exception {

        var payload = new VersionedProductDto(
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

        String response = mockMvc.perform(
                        post(URL)
                                .contentType(
                                        MediaType.APPLICATION_JSON
                                )
                                .content(
                                        objectMapper.writeValueAsString(
                                                payload
                                        )
                                )
                )
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return objectMapper.readValue(
                response,
                InboxSubmissionResult.class
        );
    }

    private void process(
            long inboxId,
            ProcessingResult expected
    ) {

        var result = coordinator.processNext()
                .orElseThrow();

        assertEquals(inboxId, result.inboxId());

        assertEquals(
                expected,
                result.outcome().result()
        );

        var stored = inboxRepository
                .findById(inboxId)
                .orElseThrow();

        assertEquals(
                InboxStatus.COMPLETED,
                stored.status()
        );

        assertEquals(
                expected,
                stored.processingResult()
        );
    }
}
