package com.cdms.core.ingestion;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.hashing.ProductContentHasher;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.inbox.persistence.InboxRepository;
import com.cdms.core.ingestion.inventory.InventoryClient;
import com.cdms.core.ingestion.scheduler.InventoryPollingService;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false",
        "cdms.inventory.page-size=100"
})
@AutoConfigureMockMvc
@Testcontainers
class IngestionIntegrationTest {

    private static final String WEBHOOK_URL =
            "/api/v1/ingestion/webhook/products";

    private static final String EXCEL_URL =
            "/api/v1/ingestion/excel/products";

    private static final Instant NOW =
            Instant.parse("2026-12-14T05:00:00Z");

    private static final String[] HEADERS = {
            "productId",
            "sourceVersion",
            "sourceUpdatedAt",
            "sku",
            "partnerSKU",
            "productName",
            "assetType",
            "hasSerial",
            "hasExpiration",
            "color",
            "size",
            "description",
            "isActive",
            "units",
            "categories"
    };

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private InventoryPollingService pollingService;

    @Autowired
    private ProductSnapshotRepository snapshotRepository;

    @Autowired
    private ProductChangeRepository changeRepository;

    @Autowired
    private ProductContentHasher contentHasher;

    @Autowired
    private InboxProcessingCoordinator coordinator;

    @Autowired
    private InboxRepository inboxRepository;

    @Autowired
    private DataSource dataSource;

    @MockitoBean
    private InventoryClient inventoryClient;

    @BeforeEach
    void setUp() throws Exception {

        // Safety guard:
        // Never truncate the local development database.
        assertTrue(postgres.isRunning());

        try (var connection = dataSource.getConnection()) {
            assertEquals(postgres.getJdbcUrl(),
                    connection.getMetaData().getURL(),
                    "Refusing to modify a non-test database");
        }

        String databaseName = jdbcClient
                .sql("SELECT current_database()")
                .query(String.class)
                .single();

        assertEquals(
                postgres.getDatabaseName(),
                databaseName
        );

        jdbcClient.sql("""
                TRUNCATE TABLE
                    product_event_inbox,
                    product_changes,
                    product_snapshots
                RESTART IDENTITY
                """).update();

        reset(inventoryClient);
    }

    // IT01
    @Test
    void shouldIngestNewProductFromScheduler() {

        var event = product(1, 1, "White");

        mockInventory(List.of(event));

        var summary = pollingService.poll();

        assertEquals(1L, summary.productsFetched());

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());
        assertDatabaseCounts(0, 0);
        assertEquals(1L, inboxRepository.count());
        processNext(ProcessingResult.NEW);
        assertDatabaseCounts(1, 1);

        assertEquals(
                IngestionSource.SCHEDULER,
                changeRepository.findByProductId(1)
                        .getFirst()
                        .ingestionSource()
        );

        assertSnapshot(1, 1, "White");
    }

    // IT02
    @Test
    void shouldIngestNewProductFromWebhook()
            throws Exception {

        var event = product(1, 1, "White");

        sendWebhook(event, "NEW");

        assertDatabaseCounts(1, 1);

        assertSnapshot(1, 1, "White");

        assertEquals(
                IngestionSource.WEBHOOK,
                changeRepository.findByProductId(1)
                        .getFirst()
                        .ingestionSource()
        );
    }

    // IT03
    @Test
    void shouldIngestNewProductFromExcel()
            throws Exception {

        var file = workbook(
                product(1, 1, "White")
        );

        mockMvc.perform(
                        multipart(EXCEL_URL).file(file)
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.submittedRows").value(1))
                .andExpect(jsonPath("$.failedRows").value(0))
                .andExpect(jsonPath("$.newlyAccepted").value(1));

        assertDatabaseCounts(0, 0);
        assertEquals(1L, inboxRepository.count());
        processNext(ProcessingResult.NEW);
        assertDatabaseCounts(1, 1);

        assertSnapshot(1, 1, "White");

        assertEquals(
                IngestionSource.EXCEL,
                changeRepository.findByProductId(1)
                        .getFirst()
                        .ingestionSource()
        );
    }

    // IT04
    @Test
    void shouldDeduplicateAcrossAllIngestionSources()
            throws Exception {

        var event = product(1, 1, "White");

        mockInventory(List.of(event));

        var summary = pollingService.poll();

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());
        assertDatabaseCounts(0, 0);
        processNext(ProcessingResult.NEW);

        sendWebhook(event, "DUPLICATE");
        assertEquals(1L, inboxRepository.count());

        mockMvc.perform(
                        multipart(EXCEL_URL)
                                .file(workbook(event))
                )
                .andExpect(status().isAccepted())
                .andExpect(
                        jsonPath("$.duplicateSubmissions")
                                .value(1)
                );

        assertEquals(1L, inboxRepository.count());
        assertTrue(coordinator.processNext().isEmpty());
        assertDatabaseCounts(1, 1);

        assertEquals(
                IngestionSource.SCHEDULER,
                changeRepository.findByProductId(1)
                        .getFirst()
                        .ingestionSource()
        );
    }

    // IT05
    @Test
    void shouldHandleConcurrentIngestionFromThreeSources()
            throws Exception {

        var event = product(1, 1, "White");
        var excelFile = workbook(event);
        mockInventory(List.of(event));

        var ready = new CountDownLatch(3);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(3);

        try {
            Callable<Boolean> schedulerTask = () -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS));
                var summary = pollingService.poll();
                assertEquals(1L, summary.productsFetched());
                assertEquals(1L, summary.totalSubmitted());
                return summary.newlyAccepted() == 1;
            };

            Callable<InboxSubmissionResult> webhookTask = () -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return submitWebhook(event);
            };

            Callable<Boolean> excelTask = () -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS));
                var response = mockMvc.perform(multipart(EXCEL_URL).file(excelFile))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.totalRows").value(1))
                        .andExpect(jsonPath("$.submittedRows").value(1))
                        .andExpect(jsonPath("$.failedRows").value(0))
                        .andReturn().getResponse().getContentAsString();
                var summary = objectMapper.readTree(response);
                long accepted = summary.get("newlyAccepted").asLong();
                long duplicates = summary.get("duplicateSubmissions").asLong();
                assertTrue(accepted == 0 || accepted == 1);
                assertEquals(1L, accepted + duplicates);
                return accepted == 1;
            };

            var schedulerFuture = executor.submit(schedulerTask);
            var webhookFuture = executor.submit(webhookTask);
            var excelFuture = executor.submit(excelTask);
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            boolean schedulerAccepted = schedulerFuture.get(30, TimeUnit.SECONDS);
            var webhook = webhookFuture.get(30, TimeUnit.SECONDS);
            boolean excelAccepted = excelFuture.get(30, TimeUnit.SECONDS);

            assertEquals(1, (schedulerAccepted ? 1 : 0)
                    + (webhook.newlyAccepted() ? 1 : 0)
                    + (excelAccepted ? 1 : 0));
            assertEquals(1L, inboxRepository.count());
            assertDatabaseCounts(0, 0);

            var expectedSource = schedulerAccepted ? IngestionSource.SCHEDULER
                    : webhook.newlyAccepted() ? IngestionSource.WEBHOOK
                    : IngestionSource.EXCEL;
            var stored = inboxRepository.findById(webhook.inboxId()).orElseThrow();
            assertEquals(InboxStatus.PENDING, stored.status());
            assertEquals(expectedSource, stored.ingestionSource());
            assertEquals(contentHasher.hash(event.product()), stored.contentHash());

            var result = processNext(ProcessingResult.NEW);
            assertEquals(webhook.inboxId(), result.inboxId());
            assertTrue(coordinator.processNext().isEmpty());
            assertDatabaseCounts(1, 1);
            assertSnapshot(1, 1, "White");
            assertEquals(expectedSource,
                    changeRepository.findByProductId(1).getFirst().ingestionSource());
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    // IT06
    @Test
    void shouldPreventStaleEventFromOverwritingSnapshot()
            throws Exception {

        sendWebhook(
                product(1, 3, "Blue"),
                "NEW"
        );

        mockInventory(List.of(
                product(1, 2, "Red")
        ));

        var summary = pollingService.poll();

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());
        processNext(ProcessingResult.STALE);

        mockMvc.perform(
                        multipart(EXCEL_URL)
                                .file(workbook(
                                        product(1, 1, "White")
                                ))
                )
                .andExpect(status().isAccepted())
                .andExpect(
                        jsonPath("$.newlyAccepted")
                                .value(1)
                );

        processNext(ProcessingResult.STALE);
        assertEquals(3L, inboxRepository.count());
        assertTrue(coordinator.processNext().isEmpty());
        assertSnapshot(1, 3, "Blue");

        assertDatabaseCounts(1, 1);
    }

    // IT07
    @Test
    void shouldSupportPartialExcelFailureAndReupload()
            throws Exception {

        var file = workbook(
                product(1, 1, "White"),
                product(-1, 1, "Red"),
                product(2, 1, "Blue")
        );

        mockMvc.perform(
                        multipart(EXCEL_URL).file(file)
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(3))
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(1))
                .andExpect(jsonPath("$.newlyAccepted").value(2))
                .andExpect(
                        jsonPath("$.errors[0].rowNumber")
                                .value(3)
                );

        assertDatabaseCounts(0, 0);
        assertEquals(2L, inboxRepository.count());

        mockMvc.perform(
                        multipart(EXCEL_URL).file(file)
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(1))
                .andExpect(
                        jsonPath("$.duplicateSubmissions")
                                .value(2)
                );

        assertDatabaseCounts(0, 0);
        assertEquals(2L, inboxRepository.count());
        processNext(ProcessingResult.NEW);
        processNext(ProcessingResult.NEW);
        assertTrue(coordinator.processNext().isEmpty());
        assertDatabaseCounts(2, 2);

        assertSnapshot(1, 1, "White");
        assertSnapshot(2, 1, "Blue");
    }

    // IT08
    @Test
    void shouldRejectInvalidWorkbookWithoutDatabaseWrites()
            throws Exception {

        var file = new MockMultipartFile(
                "file",
                "corrupted.xlsx",
                "application/octet-stream",
                new byte[]{1, 2, 3, 4}
        );

        mockMvc.perform(
                        multipart(EXCEL_URL).file(file)
                )
                .andExpect(status().isBadRequest());

        assertDatabaseCounts(0, 0);
        assertEquals(0L, inboxRepository.count());
    }

    // IT09
    @Test
    void shouldPreserveCanonicalHashAcrossSources()
            throws Exception {

        var event = product(1, 1, "White");

        String expectedHash =
                contentHasher.hash(event.product());

        mockInventory(List.of(event));

        pollingService.poll();
        processNext(ProcessingResult.NEW);

        assertEquals(
                expectedHash,
                snapshotRepository.findById(1)
                        .orElseThrow()
                        .contentHash()
        );

        var existing = inboxRepository.findByIdentity(1, 1L, expectedHash).orElseThrow();
        assertEquals(expectedHash, existing.contentHash());
        sendWebhook(event, "DUPLICATE");

        mockMvc.perform(
                        multipart(EXCEL_URL)
                                .file(workbook(event))
                )
                .andExpect(status().isAccepted())
                .andExpect(
                        jsonPath("$.duplicateSubmissions")
                                .value(1)
                );

        assertEquals(
                expectedHash,
                snapshotRepository.findById(1)
                        .orElseThrow()
                        .contentHash()
        );

        assertEquals(
                expectedHash,
                changeRepository.findByProductId(1)
                        .getFirst()
                        .currentHash()
        );

        assertEquals(1L, inboxRepository.count());
        assertTrue(coordinator.processNext().isEmpty());
        assertDatabaseCounts(1, 1);
    }

    // IT10
    @Test
    void shouldPaginateSnapshotsCorrectly()
            throws Exception {

        for (int i = 1; i <= 5; i++) {

            sendWebhook(
                    product(i, 1, "White"),
                    "NEW"
            );
        }

        mockMvc.perform(
                        get("/api/v1/products")
                                .param("pageIndex", "0")
                                .param("pageSize", "2")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].productId").value(1))
                .andExpect(jsonPath("$.items[1].productId").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        mockMvc.perform(
                        get("/api/v1/products")
                                .param("pageIndex", "2")
                                .param("pageSize", "2")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productId").value(5))
                .andExpect(jsonPath("$.hasNext").value(false));

        mockMvc.perform(
                        get("/api/v1/products")
                                .param("pageIndex", "3")
                                .param("pageSize", "2")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));

        assertDatabaseCounts(5, 5);
    }

    // IT11
    @Test
    void shouldApplyCombinedHistoryFilters()
            throws Exception {

        sendWebhook(
                product(1, 1, "White"),
                "NEW"
        );

        sendWebhook(
                product(1, 2, "Red"),
                "UPDATED"
        );

        mockMvc.perform(
                        multipart(EXCEL_URL)
                                .file(workbook(
                                        product(1, 3, "Blue"),
                                        product(2, 1, "Green")
                                ))
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.newlyAccepted").value(2))
                .andExpect(jsonPath("$.duplicateSubmissions").value(0));

        assertDatabaseCounts(1, 2);
        // Process both rows; their product IDs are independent.
        var first = coordinator.processNext().orElseThrow();
        var second = coordinator.processNext().orElseThrow();
        assertEquals(java.util.Set.of(ProcessingResult.UPDATED, ProcessingResult.NEW),
                java.util.Set.of(first.outcome().result(), second.outcome().result()));
        assertTrue(coordinator.processNext().isEmpty());

        mockMvc.perform(
                        get("/api/v1/changes")
                                .param("productId", "1")
                                .param("changeType", "UPDATED")
                                .param("ingestionSource", "EXCEL")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productId").value(1))
                .andExpect(jsonPath("$.items[0].sourceVersion").value(3))
                .andExpect(jsonPath("$.items[0].ingestionSource").value("EXCEL"))
                .andExpect(jsonPath("$.items[0].changeType").value("UPDATED"));

        mockMvc.perform(
                        get("/api/v1/changes")
                                .param("productId", "1")
                                .param("changeType", "NEW")
                                .param("ingestionSource", "EXCEL")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        assertDatabaseCounts(2, 4);
    }

    // IT12
    @Test
    void shouldReturnProductHistoryInDescendingVersionOrder()
            throws Exception {

        sendWebhook(product(1, 1, "White"), "NEW");
        sendWebhook(product(1, 2, "Red"), "UPDATED");
        sendWebhook(product(1, 3, "Blue"), "UPDATED");

        mockMvc.perform(
                        get("/api/v1/products/1/changes")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].sourceVersion").value(3))
                .andExpect(jsonPath("$.items[1].sourceVersion").value(2))
                .andExpect(jsonPath("$.items[2].sourceVersion").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));

        mockMvc.perform(
                        get("/api/v1/products/999/changes")
                )
                .andExpect(status().isNotFound());

        assertDatabaseCounts(1, 3);
    }

    // IT13
    @Test
    void shouldPaginateGlobalChangeHistory()
            throws Exception {

        sendWebhook(product(1, 1, "White"), "NEW");
        sendWebhook(product(2, 1, "Red"), "NEW");
        sendWebhook(product(3, 1, "Blue"), "NEW");

        mockMvc.perform(
                        get("/api/v1/changes")
                                .param("pageIndex", "0")
                                .param("pageSize", "2")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].productId").value(3))
                .andExpect(jsonPath("$.items[1].productId").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        mockMvc.perform(
                        get("/api/v1/changes")
                                .param("pageIndex", "1")
                                .param("pageSize", "2")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productId").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));

        assertDatabaseCounts(3, 3);
    }

    // IT14
    @Test
    void shouldMaintainHashChainAcrossThreeSources()
            throws Exception {

        var version1 = product(1, 1, "White");
        var version2 = product(1, 2, "Red");
        var version3 = product(1, 3, "Blue");

        mockInventory(List.of(version1));

        pollingService.poll();
        processNext(ProcessingResult.NEW);

        sendWebhook(version2, "UPDATED");

        mockMvc.perform(
                        multipart(EXCEL_URL)
                                .file(workbook(version3))
                )
                .andExpect(status().isAccepted())
                .andExpect(
                        jsonPath("$.newlyAccepted").value(1)
                );

        processNext(ProcessingResult.UPDATED);
        assertEquals(3L, inboxRepository.count());
        assertTrue(coordinator.processNext().isEmpty());

        var changes =
                changeRepository.findByProductId(1);

        assertEquals(3, changes.size());

        assertNull(
                changes.get(0).previousHash()
        );

        assertEquals(
                changes.get(0).currentHash(),
                changes.get(1).previousHash()
        );

        assertEquals(
                changes.get(1).currentHash(),
                changes.get(2).previousHash()
        );

        var snapshot = snapshotRepository
                .findById(1)
                .orElseThrow();

        assertEquals(
                changes.get(2).currentHash(),
                snapshot.contentHash()
        );

        assertEquals(
                List.of(
                        IngestionSource.SCHEDULER,
                        IngestionSource.WEBHOOK,
                        IngestionSource.EXCEL
                ),
                changes.stream()
                        .map(change -> change.ingestionSource())
                        .toList()
        );

        assertSnapshot(1, 3, "Blue");

        assertDatabaseCounts(1, 3);
    }

    // ==================================================
    // Helper methods
    // ==================================================

    private void mockInventory(
            List<VersionedProductDto> events
    ) {

        doReturn(events)
                .when(inventoryClient)
                .fetchProducts(0, 100);
    }

    private InboxSubmissionResult submitWebhook(
            VersionedProductDto event
    ) throws Exception {

        String response = mockMvc.perform(
                        post(WEBHOOK_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsBytes(event))
                )
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return objectMapper.readValue(response, InboxSubmissionResult.class);
    }

    private void sendWebhook(
            VersionedProductDto event,
            String expectedResult
    ) throws Exception {

        var submission = submitWebhook(event);

        if ("DUPLICATE".equals(expectedResult)) {
            // In these sequential scenarios the identical event was already
            // processed by the Scheduler. No new business execution is needed.
            assertEquals(false, submission.newlyAccepted());
            var existing = inboxRepository.findById(submission.inboxId()).orElseThrow();
            assertEquals(InboxStatus.COMPLETED, existing.status());
            assertEquals(event.product().productId().intValue(), existing.productId());
            assertEquals(event.sourceVersion().longValue(), existing.sourceVersion());
            assertEquals(contentHasher.hash(event.product()), existing.contentHash());
            assertTrue(coordinator.processNext().isEmpty());
            return;
        }

        assertTrue(submission.newlyAccepted());
        assertEquals(InboxStatus.PENDING, submission.status());
        var result = processNext(ProcessingResult.valueOf(expectedResult));
        assertEquals(submission.inboxId(), result.inboxId());
    }

    private com.cdms.core.inbox.domain.InboxProcessingResult processNext(
            ProcessingResult expected
    ) {
        var result = coordinator.processNext().orElseThrow();
        assertEquals(expected, result.outcome().result());
        var stored = inboxRepository.findById(result.inboxId()).orElseThrow();
        assertEquals(InboxStatus.COMPLETED, stored.status());
        assertEquals(expected, stored.processingResult());
        return result;
    }

    private void assertDatabaseCounts(
            long snapshots,
            long changes
    ) {

        assertEquals(
                snapshots,
                snapshotRepository.count()
        );

        assertEquals(
                changes,
                changeRepository.count()
        );
    }

    private void assertSnapshot(
            int productId,
            long expectedVersion,
            String expectedColor
    ) {

        var snapshot = snapshotRepository
                .findById(productId)
                .orElseThrow();

        assertEquals(
                expectedVersion,
                snapshot.sourceVersion()
        );

        assertEquals(
                expectedColor,
                snapshot.product().color()
        );
    }

    private VersionedProductDto product(
            int productId,
            long version,
            String color
    ) {

        return new VersionedProductDto(
                version,
                NOW.plusSeconds(version),
                new ProductDto(
                        productId,
                        "SKU-" + productId,
                        "PARTNER-" + productId,
                        "Integration Test Product",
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

    private MockMultipartFile workbook(
            VersionedProductDto... events
    ) throws Exception {

        try (
                var workbook = new XSSFWorkbook();
                var output = new ByteArrayOutputStream()
        ) {

            var sheet = workbook.createSheet("Products");

            var header = sheet.createRow(0);

            for (int i = 0; i < HEADERS.length; i++) {

                header.createCell(i)
                        .setCellValue(HEADERS[i]);
            }

            int rowIndex = 1;

            for (var event : events) {

                Row row = sheet.createRow(rowIndex++);

                var product = event.product();

                row.createCell(0)
                        .setCellValue(product.productId());

                row.createCell(1)
                        .setCellValue(
                                Long.toString(event.sourceVersion())
                        );

                row.createCell(2)
                        .setCellValue(
                                event.sourceUpdatedAt().toString()
                        );

                row.createCell(3)
                        .setCellValue(product.sku());

                row.createCell(4)
                        .setCellValue(product.partnerSKU());

                row.createCell(5)
                        .setCellValue(product.productName());

                row.createCell(6)
                        .setCellValue(product.assetType());

                row.createCell(7)
                        .setCellValue(product.hasSerial());

                row.createCell(8)
                        .setCellValue(product.hasExpiration());

                row.createCell(9)
                        .setCellValue(product.color());

                row.createCell(10)
                        .setCellValue(product.size());

                row.createCell(11)
                        .setCellValue(product.description());

                row.createCell(12)
                        .setCellValue(product.isActive());

                row.createCell(13)
                        .setCellValue(
                                objectMapper.writeValueAsString(
                                        product.units()
                                )
                        );

                row.createCell(14)
                        .setCellValue(
                                objectMapper.writeValueAsString(
                                        product.categories()
                                )
                        );
            }

            workbook.write(output);

            return new MockMultipartFile(
                    "file",
                    "products.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    output.toByteArray()
            );
        }
    }
}
