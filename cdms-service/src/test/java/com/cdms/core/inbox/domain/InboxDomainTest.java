package com.cdms.core.inbox.domain;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;

class InboxDomainTest {

    private static final Instant NOW =
            Instant.parse("2026-12-14T05:00:00Z");

    private static final String HASH =
            "a".repeat(64);

    @Test
    void shouldIdentifyTerminalStatuses() {

        assertTrue(
                InboxStatus.COMPLETED.isTerminal()
        );

        assertTrue(
                InboxStatus.DEAD.isTerminal()
        );

        assertFalse(
                InboxStatus.PENDING.isTerminal()
        );

        assertFalse(
                InboxStatus.PROCESSING.isTerminal()
        );

        assertFalse(
                InboxStatus.RETRY.isTerminal()
        );
    }

    @Test
    void shouldClaimPendingEvent() {

        var event = create(
                InboxStatus.PENDING,
                null,
                0,
                NOW,
                null
        );

        assertTrue(event.isClaimableAt(NOW));
    }

    @Test
    void shouldNotClaimRetryBeforeScheduledTime() {

        var event = create(
                InboxStatus.RETRY,
                null,
                1,
                NOW.plusSeconds(10),
                null
        );

        assertFalse(event.isClaimableAt(NOW));
    }

    @Test
    void shouldClaimRetryWhenScheduledTimeArrives() {

        var event = create(
                InboxStatus.RETRY,
                null,
                1,
                NOW.plusSeconds(10),
                null
        );

        assertTrue(
                event.isClaimableAt(
                        NOW.plusSeconds(10)
                )
        );
    }

    @Test
    void shouldNotClaimCompletedEvent() {

        var event = create(
                InboxStatus.COMPLETED,
                ProcessingResult.NEW,
                0,
                NOW,
                NOW
        );

        assertFalse(
                event.isClaimableAt(
                        NOW.plusSeconds(100)
                )
        );

        assertTrue(event.isTerminal());
    }

    @Test
    void shouldNotClaimDeadEvent() {

        var event = create(
                InboxStatus.DEAD,
                null,
                5,
                NOW,
                NOW
        );

        assertFalse(event.isClaimableAt(NOW));
        assertTrue(event.isTerminal());
    }

    @Test
    void shouldNotClaimProcessingEvent() {

        var event = create(
                InboxStatus.PROCESSING,
                null,
                0,
                NOW,
                null
        );

        assertFalse(event.isClaimableAt(NOW));
    }

    @Test
    void shouldRejectCompletedEventWithoutResult() {

        assertThrows(
                IllegalArgumentException.class,
                () -> create(
                        InboxStatus.COMPLETED,
                        null,
                        0,
                        NOW,
                        NOW
                )
        );
    }

    @Test
    void shouldRejectCompletedEventWithoutTimestamp() {

        assertThrows(
                IllegalArgumentException.class,
                () -> create(
                        InboxStatus.COMPLETED,
                        ProcessingResult.NEW,
                        0,
                        NOW,
                        null
                )
        );
    }

    @Test
    void shouldRejectPendingEventWithResult() {

        assertThrows(
                IllegalArgumentException.class,
                () -> create(
                        InboxStatus.PENDING,
                        ProcessingResult.NEW,
                        0,
                        NOW,
                        null
                )
        );
    }

    @Test
    void shouldRejectNegativeAttemptCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> create(
                        InboxStatus.PENDING,
                        null,
                        -1,
                        NOW,
                        null
                )
        );
    }

    @Test
    void shouldConvertInboxEventToProductEvent() {

        var inboxEvent = create(
                InboxStatus.PENDING,
                null,
                0,
                NOW,
                null
        );

        var event = inboxEvent.toProductEvent();

        assertEquals(1, event.productId());
        assertEquals(13L, event.sourceVersion());

        assertEquals(
                IngestionSource.WEBHOOK,
                event.source()
        );

        assertEquals(NOW, event.receivedAt());

        assertEquals(
                NOW,
                event.data().sourceUpdatedAt()
        );

        assertEquals(
                inboxEvent.product(),
                event.data().product()
        );
    }

    @Test
    void shouldRejectInvalidSubmissionHash() {

        var event = create(
                InboxStatus.PENDING,
                null,
                0,
                NOW,
                null
        ).toProductEvent();

        assertThrows(
                IllegalArgumentException.class,
                () -> new InboxSubmission(
                        event,
                        "invalid-hash"
                )
        );
    }

    @Test
    void shouldExposeSubmissionIdentity() {

        var event = create(
                InboxStatus.PENDING,
                null,
                0,
                NOW,
                null
        ).toProductEvent();

        var submission =
                new InboxSubmission(event, HASH);

        assertEquals(1, submission.productId());
        assertEquals(13L, submission.sourceVersion());
        assertEquals(HASH, submission.contentHash());
    }

    @Test
    void shouldRejectInvalidSubmissionResultId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new InboxSubmissionResult(
                        0,
                        true,
                        InboxStatus.PENDING
                )
        );
    }

    private InboxEvent create(
            InboxStatus status,
            ProcessingResult result,
            int attemptCount,
            Instant nextRetryAt,
            Instant processedAt
    ) {

        var product = new ProductDto(
                1,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                "Green",
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );

        return new InboxEvent(
                1L,
                1,
                13L,
                IngestionSource.WEBHOOK,
                HASH,
                product,
                NOW,
                status,
                result,
                attemptCount,
                nextRetryAt,
                null,
                NOW,
                processedAt
        );
    }
}