package com.cdms.core.change.detection;

import java.util.Objects;
import java.util.Optional;

import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.ProcessingResult;

public record ChangeDecision(
        ProcessingResult result
) {

    public ChangeDecision {

        Objects.requireNonNull(
                result,
                "Processing result must not be null"
        );
    }

    public boolean shouldUpdateSnapshot() {

        return switch (result) {
            case NEW, UPDATED, NO_CHANGE -> true;
            case DUPLICATE, STALE, CONFLICT -> false;
        };
    }

    public boolean shouldInsertHistory() {

        return switch (result) {
            case NEW, UPDATED -> true;
            case DUPLICATE, STALE, CONFLICT, NO_CHANGE -> false;
        };
    }

    public Optional<ChangeType> changeType() {

        return switch (result) {
            case NEW -> Optional.of(ChangeType.NEW);
            case UPDATED -> Optional.of(ChangeType.UPDATED);
            default -> Optional.empty();
        };
    }
}