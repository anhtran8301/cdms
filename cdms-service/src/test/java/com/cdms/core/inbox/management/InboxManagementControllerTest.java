package com.cdms.core.inbox.management;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cdms.core.change.query.PageQuery;
import com.cdms.core.change.query.PageResponse;
import com.cdms.core.inbox.domain.InboxStatus;

@WebMvcTest(InboxManagementController.class)
@ActiveProfiles("dev")
@Import(InboxManagementExceptionHandler.class)
class InboxManagementControllerTest {

    private static final String URL =
            "/api/v1/inbox/events";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InboxManagementService service;

    @Test
    void shouldListInboxEvents() throws Exception {

        var query = new InboxEventQuery(
                InboxStatus.DEAD,
                1,
                new PageQuery(0, 20)
        );

        when(service.getEvents(query))
                .thenReturn(
                        new PageResponse<>(
                                List.of(),
                                0,
                                20,
                                false
                        )
                );

        mockMvc.perform(
                        get(URL)
                                .param("status", "DEAD")
                                .param("productId", "1")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());

        verify(service).getEvents(query);
    }

    @Test
    void shouldRejectInvalidStatus() throws Exception {

        mockMvc.perform(
                        get(URL)
                                .param("status", "UNKNOWN")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidPagination() throws Exception {

        mockMvc.perform(
                        get(URL)
                                .param("pageSize", "101")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldAcceptReplay() throws Exception {

        when(service.replay(1L))
                .thenReturn(
                        new InboxReplayResult(
                                1L,
                                InboxStatus.PENDING,
                                0,
                                Instant.parse(
                                        "2026-12-17T04:00:00Z"
                                )
                        )
                );

        mockMvc.perform(
                        post(URL + "/1/replay")
                )
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.inboxId").value(1))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attemptCount").value(0));
    }

    @Test
    void shouldReturnNotFoundForMissingEvent()
            throws Exception {

        when(service.getEvent(999L))
                .thenThrow(
                        new InboxEventNotFoundException(999)
                );

        mockMvc.perform(get(URL + "/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturnNotFoundForMissingReplay()
            throws Exception {

        when(service.replay(999L))
                .thenThrow(
                        new InboxEventNotFoundException(999)
                );

        mockMvc.perform(
                        post(URL + "/999/replay")
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRejectReplayOfNonDeadEvent()
            throws Exception {

        when(service.replay(1L))
                .thenThrow(
                        new InboxReplayConflictException(
                                1,
                                InboxStatus.COMPLETED
                        )
                );

        mockMvc.perform(
                        post(URL + "/1/replay")
                )
                .andExpect(status().isConflict());
    }

    @Test
    void shouldReturnServiceUnavailable()
            throws Exception {

        when(service.replay(1L))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        mockMvc.perform(
                        post(URL + "/1/replay")
                )
                .andExpect(
                        status().isServiceUnavailable()
                );
    }
}