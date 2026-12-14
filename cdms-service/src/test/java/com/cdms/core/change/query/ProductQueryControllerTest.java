package com.cdms.core.change.query;

import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;

@WebMvcTest(ProductQueryController.class)
@Import(ProductQueryExceptionHandler.class)
class ProductQueryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductQueryService queryService;

    @Test
    void shouldReturnSnapshotPage() throws Exception {

        var query = new PageQuery(0, 20);

        when(queryService.getSnapshots(query))
                .thenReturn(new PageResponse<>(
                        List.of(), 0, 20, false
                ));

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageIndex").value(0))
                .andExpect(jsonPath("$.pageSize").value(20))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    void shouldRejectInvalidPagination() throws Exception {

        mockMvc.perform(get("/api/v1/products")
                        .param("pageSize", "101"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(queryService);
    }

    @Test
    void shouldReturnNotFound() throws Exception {

        when(queryService.getSnapshot(999999))
                .thenThrow(
                        new ProductSnapshotNotFoundException(
                                999999
                        )
                );

        mockMvc.perform(get("/api/v1/products/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void shouldReturnProductHistory() throws Exception {

        var query = new ChangeHistoryQuery(
                1,
                null,
                null,
                new PageQuery(0, 20)
        );

        when(queryService.getProductChanges(query))
                .thenReturn(new PageResponse<>(
                        List.of(), 0, 20, false
                ));

        mockMvc.perform(
                        get("/api/v1/products/1/changes")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    void shouldApplyHistoryFilters() throws Exception {

        var query = new ChangeHistoryQuery(
                1,
                ChangeType.UPDATED,
                IngestionSource.EXCEL,
                new PageQuery(0, 10)
        );

        when(queryService.getChanges(query))
                .thenReturn(new PageResponse<>(
                        List.of(), 0, 10, false
                ));

        mockMvc.perform(get("/api/v1/changes")
                        .param("productId", "1")
                        .param("changeType", "UPDATED")
                        .param("ingestionSource", "EXCEL")
                        .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageSize").value(10));

        verify(queryService).getChanges(query);
    }

    @Test
    void shouldRejectInvalidEnumFilter() throws Exception {

        mockMvc.perform(get("/api/v1/changes")
                        .param("changeType", "UNKNOWN"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(queryService);
    }

    @Test
    void shouldReturnServiceUnavailable() throws Exception {

        when(queryService.getSnapshot(1))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        mockMvc.perform(get("/api/v1/products/1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void shouldReturnInternalServerError() throws Exception {

        when(queryService.getSnapshot(1))
                .thenThrow(
                        new IllegalStateException(
                                "Unexpected error"
                        )
                );

        mockMvc.perform(get("/api/v1/products/1"))
                .andExpect(status().isInternalServerError());
    }
}