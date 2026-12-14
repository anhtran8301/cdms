package com.cdms.core.ingestion.excel;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web
        .servlet.MockMvc;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cdms.core.change.domain.ProcessingResult;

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

    @Test
    void shouldReturnSuccessfulUploadSummary()
            throws Exception {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                2,
                2,
                0,
                Map.of(
                        ProcessingResult.NEW, 1L,
                        ProcessingResult.DUPLICATE, 1L
                ),
                List.of(),
                20
        );

        when(ingestionService.ingest(any()))
                .thenReturn(summary);

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filename")
                        .value("products.xlsx"))
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.processedRows").value(2))
                .andExpect(jsonPath("$.failedRows").value(0))
                .andExpect(jsonPath("$.results.NEW").value(1))
                .andExpect(jsonPath("$.results.DUPLICATE").value(1));
    }

    @Test
    void shouldReturnPartialFailureSummary()
            throws Exception {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                2,
                1,
                1,
                Map.of(
                        ProcessingResult.UPDATED, 1L
                ),
                List.of(new ExcelRowError(
                        3,
                        null,
                        "INVALID_ROW",
                        "Invalid product"
                )),
                20
        );

        when(ingestionService.ingest(any()))
                .thenReturn(summary);

        mockMvc.perform(multipart(URL).file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.processedRows").value(1))
                .andExpect(jsonPath("$.failedRows").value(1))
                .andExpect(jsonPath("$.errors[0].rowNumber")
                        .value(3));
    }

    @Test
    void shouldRejectMissingFile()
            throws Exception {

        mockMvc.perform(multipart(URL))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ingestionService);
    }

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
}