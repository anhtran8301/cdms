
package com.cdms.core.ingestion.excel;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;

import javax.sql.DataSource;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox
        .application.InboxSubmissionService;
import com.cdms.core.inbox
        .domain.InboxStatus;
import com.cdms.core.inbox.persistence.InboxRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
class ExcelDurabilityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final String URL =
            "/api/v1/ingestion/excel/products";

    private static final Instant NOW =
            Instant.parse("2026-12-17T05:00:00Z");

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

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InboxRepository inboxRepository;

    @Autowired
    private InboxSubmissionService submissionService;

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
    void shouldDurablyAcceptExcelRowsWithoutProcessing()
            throws Exception {

        var file = workbook(
                product(1, 1, "White"),
                product(2, 1, "Blue")
        );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(0))
                .andExpect(jsonPath("$.newlyAccepted").value(2))
                .andExpect(jsonPath("$.duplicateSubmissions").value(0));

        assertEquals(2L, inboxRepository.count());
        assertEquals(2L, countByStatus("PENDING"));

        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());
    }

    // IT02
    @Test
    void shouldDeduplicateRepeatedExcelUpload()
            throws Exception {

        var file = workbook(
                product(1, 1, "White"),
                product(2, 1, "Blue")
        );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.newlyAccepted").value(2));

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.newlyAccepted").value(0))
                .andExpect(jsonPath("$.duplicateSubmissions").value(2));

        assertEquals(2L, inboxRepository.count());
        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());
    }

    // IT03
    @Test
    void shouldPersistValidRowsAndReportInvalidRows()
            throws Exception {

        var file = workbook(
                product(1, 1, "White"),
                product(-1, 1, "Red"),
                product(2, 1, "Blue")
        );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(3))
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(1))
                .andExpect(jsonPath("$.newlyAccepted").value(2))
                .andExpect(jsonPath("$.errors[0].rowNumber").value(3));

        assertEquals(2L, inboxRepository.count());
        assertEquals(2L, countByStatus("PENDING"));

        assertEquals(0L, changes.count());
    }

    // IT04
    @Test
    void shouldRejectInvalidWorkbookWithoutWrites()
            throws Exception {

        var file = new MockMultipartFile(
                "file",
                "invalid.xlsx",
                "application/octet-stream",
                new byte[]{1, 2, 3, 4}
        );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isBadRequest());

        assertEquals(0L, inboxRepository.count());
        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());
    }

    // IT05
    @Test
    void shouldProcessAcceptedExcelEvent()
            throws Exception {

        mockMvc.perform(
                        multipart(URL).file(
                                workbook(
                                        product(1, 1, "White")
                                )
                        )
                )
                .andExpect(status().isAccepted());

        var result = coordinator.processNext()
                .orElseThrow();

        assertEquals(
                ProcessingResult.NEW,
                result.outcome().result()
        );

        var inbox = inboxRepository
                .findById(result.inboxId())
                .orElseThrow();

        assertEquals(InboxStatus.COMPLETED, inbox.status());

        assertEquals(
                IngestionSource.EXCEL,
                inbox.ingestionSource()
        );

        assertEquals(1L, snapshots.count());
        assertEquals(1L, changes.count());
    }

    // IT06
    @Test
    void shouldProcessNewProductVersionFromExcel()
            throws Exception {

        mockMvc.perform(
                        multipart(URL).file(
                                workbook(
                                        product(1, 1, "White")
                                )
                        )
                )
                .andExpect(status().isAccepted());

        coordinator.processNext().orElseThrow();

        mockMvc.perform(
                        multipart(URL).file(
                                workbook(
                                        product(1, 2, "Green")
                                )
                        )
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.newlyAccepted").value(1));

        assertEquals(
                1L,
                snapshots.findById(1)
                        .orElseThrow()
                        .sourceVersion()
        );

        var result = coordinator.processNext()
                .orElseThrow();

        assertEquals(
                ProcessingResult.UPDATED,
                result.outcome().result()
        );

        var snapshot = snapshots.findById(1)
                .orElseThrow();

        assertEquals(2L, snapshot.sourceVersion());
        assertEquals("Green", snapshot.product().color());

        assertEquals(2L, inboxRepository.count());
        assertEquals(1L, snapshots.count());
        assertEquals(2L, changes.count());
    }

    // IT07
    @Test
    void shouldDeduplicateExcelAgainstExistingWebhookEvent()
            throws Exception {

        var event = product(1, 1, "White");

        var webhook = submissionService.submit(
                new ProductEvent(
                        IngestionSource.WEBHOOK,
                        event,
                        Instant.now()
                )
        );

        mockMvc.perform(
                        multipart(URL).file(workbook(event))
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.submittedRows").value(1))
                .andExpect(jsonPath("$.newlyAccepted").value(0))
                .andExpect(jsonPath("$.duplicateSubmissions").value(1));

        assertEquals(1L, inboxRepository.count());

        var result = coordinator.processNext()
                .orElseThrow();

        assertEquals(webhook.inboxId(), result.inboxId());

        assertEquals(
                ProcessingResult.NEW,
                result.outcome().result()
        );

        assertEquals(
                IngestionSource.WEBHOOK,
                changes.findByProductId(1)
                        .getFirst()
                        .ingestionSource()
        );

        assertTrue(coordinator.processNext().isEmpty());

        assertEquals(1L, changes.count());
    }

    // IT08
    @Test
    void shouldPreserveEarlierSubmissionsAfterFailure()
            throws Exception {

        var file = workbook(
                product(1, 1, "White"),
                product(2, 1, "Blue"),
                product(3, 1, "Green")
        );

        // Test-only failure injection.
        // Reject the second product at the inbox database.
        jdbcClient.sql("""
                ALTER TABLE product_event_inbox
                ADD CONSTRAINT test_excel_reject_product
                CHECK (product_id <> 2) NOT VALID
                """).update();

        try {

            mockMvc.perform(multipart(URL).file(file))
                    .andExpect(status().isInternalServerError());

            // Product 1 committed before product 2 failed.
            assertEquals(1L, inboxRepository.count());
            assertEquals(1L, countByStatus("PENDING"));

            assertEquals(0L, snapshots.count());
            assertEquals(0L, changes.count());

        } finally {

            jdbcClient.sql("""
                    ALTER TABLE product_event_inbox
                    DROP CONSTRAINT IF EXISTS test_excel_reject_product
                    """).update();
        }

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.submittedRows").value(3))
                .andExpect(jsonPath("$.newlyAccepted").value(2))
                .andExpect(jsonPath("$.duplicateSubmissions").value(1));

        assertEquals(3L, inboxRepository.count());

        for (int i = 0; i < 3; i++) {

            assertEquals(
                    ProcessingResult.NEW,
                    coordinator.processNext()
                            .orElseThrow()
                            .outcome()
                            .result()
            );
        }

        assertTrue(coordinator.processNext().isEmpty());

        assertEquals(3L, snapshots.count());
        assertEquals(3L, changes.count());
    }

    private long countByStatus(String status) {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_event_inbox
                WHERE status = :status
                """)
                .param("status", status)
                .query(Long.class)
                .single();
    }

    private VersionedProductDto product(
            int id,
            long version,
            String color
    ) {

        return new VersionedProductDto(
                version,
                NOW.plusSeconds(version),

                new ProductDto(
                        id,
                        "SKU-" + id,
                        "PARTNER-" + id,
                        "Excel Test Product",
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

                var row = sheet.createRow(rowIndex++);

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
