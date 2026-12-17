
package com.cdms.core.ingestion.excel;

import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.status;

@WebMvcTest(ExcelUploadController.class)
@Import(ExcelUploadExceptionHandler.class)
class ExcelUploadControllerTest {

    private static final String URL =
            "/api/v1/ingestion/excel/products";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExcelIngestionService ingestionService;

    private final MockMultipartFile file =
            new MockMultipartFile(
                    "file",
                    "products.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    new byte[]{1, 2, 3}
            );

    // TC01
    @Test
    void shouldReturnSuccessfulUploadSummary()
            throws Exception {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                2L,
                2L,
                0L,
                1L,
                1L,
                List.of(),
                10L
        );

        when(ingestionService.ingest(any()))
                .thenReturn(summary);

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.filename")
                        .value("products.xlsx"))
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(0))
                .andExpect(jsonPath("$.newlyAccepted").value(1))
                .andExpect(jsonPath("$.duplicateSubmissions").value(1))
                .andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(jsonPath("$.durationMs").value(10))
                .andExpect(jsonPath("$.processedRows").doesNotExist())
                .andExpect(jsonPath("$.results").doesNotExist());

        verify(ingestionService).ingest(any());
    }

    // TC02
    @Test
    void shouldReturnPartialFailureSummary()
            throws Exception {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                3L,
                2L,
                1L,
                1L,
                1L,
                List.of(
                        new ExcelRowError(
                                3,
                                -1,
                                "INVALID_ROW",
                                "Invalid product ID"
                        )
                ),
                10L
        );

        when(ingestionService.ingest(any()))
                .thenReturn(summary);

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(3))
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(1))
                .andExpect(jsonPath("$.newlyAccepted").value(1))
                .andExpect(jsonPath("$.duplicateSubmissions").value(1))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].rowNumber").value(3))
                .andExpect(jsonPath("$.errors[0].productId").value(-1))
                .andExpect(jsonPath("$.errors[0].errorCode")
                        .value("INVALID_ROW"));
    }

    // TC03
    @Test
    void shouldRejectMissingFile()
            throws Exception {

        mockMvc.perform(multipart(URL))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ingestionService);
    }

    // TC04
    @Test
    void shouldRejectInvalidWorkbook()
            throws Exception {

        when(ingestionService.ingest(any()))
                .thenThrow(
                        new ExcelValidationException(
                                "Invalid workbook"
                        )
                );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // TC05
    @Test
    void shouldReturnServiceUnavailable()
            throws Exception {

        when(ingestionService.ingest(any()))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    // TC06
    @Test
    void shouldReturnInternalServerError()
            throws Exception {

        when(ingestionService.ingest(any()))
                .thenThrow(
                        new IllegalStateException(
                                "Unexpected failure"
                        )
                );

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500));
    }

    // TC07 - New
    @Test
    void shouldAcceptUploadContainingOnlyDuplicates()
            throws Exception {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                2L,
                2L,
                0L,
                0L,
                2L,
                List.of(),
                10L
        );

        when(ingestionService.ingest(any()))
                .thenReturn(summary);

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.submittedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(0))
                .andExpect(jsonPath("$.newlyAccepted").value(0))
                .andExpect(jsonPath("$.duplicateSubmissions").value(2))
                .andExpect(jsonPath("$.errors").isEmpty());
    }

    // TC08 - New
    @Test
    void shouldReturnSummaryWhenAllRowsAreInvalid()
            throws Exception {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                2L,
                0L,
                2L,
                0L,
                0L,
                List.of(
                        new ExcelRowError(
                                2,
                                -1,
                                "INVALID_ROW",
                                "Invalid product ID"
                        ),
                        new ExcelRowError(
                                3,
                                -2,
                                "INVALID_ROW",
                                "Invalid product ID"
                        )
                ),
                10L
        );

        when(ingestionService.ingest(any()))
                .thenReturn(summary);

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.submittedRows").value(0))
                .andExpect(jsonPath("$.failedRows").value(2))
                .andExpect(jsonPath("$.newlyAccepted").value(0))
                .andExpect(jsonPath("$.duplicateSubmissions").value(0))
                .andExpect(jsonPath("$.errors.length()").value(2));
    }
}
