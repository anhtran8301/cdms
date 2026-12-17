package com.cdms.core.inbox.management;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.core.change.query.PageQuery;
import com.cdms.core.change.query.PageResponse;
import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxStatus;

@RestController
@Profile("dev")
@RequestMapping("/api/v1/inbox/events")
public class InboxManagementController {

    private final InboxManagementService service;

    public InboxManagementController(
            InboxManagementService service
    ) {

        this.service = service;
    }

    @GetMapping
    public PageResponse<InboxEvent> getEvents(

            @RequestParam(required = false)
            InboxStatus status,

            @RequestParam(required = false)
            Integer productId,

            @RequestParam(defaultValue = "0")
            int pageIndex,

            @RequestParam(defaultValue = "20")
            int pageSize
    ) {

        return service.getEvents(
                new InboxEventQuery(
                        status,
                        productId,
                        new PageQuery(pageIndex, pageSize)
                )
        );
    }

    @GetMapping("/{id}")
    public InboxEvent getEvent(
            @PathVariable long id
    ) {

        return service.getEvent(id);
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<InboxReplayResult> replay(
            @PathVariable long id
    ) {

        return ResponseEntity.accepted()
                .body(service.replay(id));
    }
}