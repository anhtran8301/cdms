package com.cdms.core.change.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.ProcessingResult;

class ChangeDecisionTest {

    @Test
    void shouldPersistNewProductAndHistory() {

        var decision = new ChangeDecision(
                ProcessingResult.NEW
        );

        assertTrue(decision.shouldUpdateSnapshot());
        assertTrue(decision.shouldInsertHistory());

        assertEquals(
                ChangeType.NEW,
                decision.changeType().orElseThrow()
        );
    }

    @Test
    void shouldPersistUpdatedProductAndHistory() {

        var decision = new ChangeDecision(
                ProcessingResult.UPDATED
        );

        assertTrue(decision.shouldUpdateSnapshot());
        assertTrue(decision.shouldInsertHistory());

        assertEquals(
                ChangeType.UPDATED,
                decision.changeType().orElseThrow()
        );
    }

    @Test
    void shouldIgnoreDuplicate() {

        assertNoPersistence(
                ProcessingResult.DUPLICATE
        );
    }

    @Test
    void shouldIgnoreStaleEvent() {

        assertNoPersistence(
                ProcessingResult.STALE
        );
    }

    @Test
    void shouldIgnoreConflictingEvent() {

        assertNoPersistence(
                ProcessingResult.CONFLICT
        );
    }

    @Test
    void shouldUpdateOnlySnapshotForNoChange() {

        var decision = new ChangeDecision(
                ProcessingResult.NO_CHANGE
        );

        assertTrue(decision.shouldUpdateSnapshot());
        assertFalse(decision.shouldInsertHistory());
        assertTrue(decision.changeType().isEmpty());
    }

    private void assertNoPersistence(
            ProcessingResult result
    ) {

        var decision = new ChangeDecision(result);

        assertFalse(decision.shouldUpdateSnapshot());
        assertFalse(decision.shouldInsertHistory());
        assertTrue(decision.changeType().isEmpty());
    }
}