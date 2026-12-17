package com.cdms.core.inbox.management;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.change.query.PageResponse;
import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.persistence.InboxRepository;

@Service
public class InboxManagementService {

    private final InboxRepository repository;

    public InboxManagementService(
            InboxRepository repository
    ) {

        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PageResponse<InboxEvent> getEvents(
            InboxEventQuery query
    ) {

        return PageResponse.from(
                repository.findEvents(query),
                query.page()
        );
    }

    @Transactional(readOnly = true)
    public InboxEvent getEvent(long inboxId) {

        validateId(inboxId);

        return repository.findById(inboxId)
                .orElseThrow(() ->
                        new InboxEventNotFoundException(
                                inboxId
                        )
                );
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboxReplayResult replay(long inboxId) {

        validateId(inboxId);

        var result = repository.replayDead(inboxId);

        if (result.isPresent()) {
            return result.get();
        }

        var event = repository.findById(inboxId)
                .orElseThrow(() ->
                        new InboxEventNotFoundException(
                                inboxId
                        )
                );

        throw new InboxReplayConflictException(
                inboxId,
                event.status()
        );
    }

    private void validateId(long inboxId) {

        if (inboxId <= 0) {

            throw new IllegalArgumentException(
                    "Inbox ID must be positive"
            );
        }
    }
}