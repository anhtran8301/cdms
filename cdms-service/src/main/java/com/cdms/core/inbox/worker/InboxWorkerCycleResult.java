package com.cdms.core.inbox.worker;

import java.util.Map;
import java.util.Objects;

import com.cdms.core.change.domain.ProcessingResult;

public record InboxWorkerCycleResult(

        int processedEvents,

        Map<ProcessingResult, Long> outcomes,

        boolean failureOccurred,

        long durationMs

) {

    public InboxWorkerCycleResult {

        Objects.requireNonNull(outcomes);

        outcomes = Map.copyOf(outcomes);

        if (processedEvents < 0) {

            throw new IllegalArgumentException(
                    "Processed events must not be negative"
            );
        }

        if (durationMs < 0) {

            throw new IllegalArgumentException(
                    "Duration must not be negative"
            );
        }

        if (outcomes.values().stream()
                .anyMatch(value -> value < 0)) {

            throw new IllegalArgumentException(
                    "Outcome counts must not be negative"
            );
        }

        long total = outcomes.values()
                .stream()
                .mapToLong(Long::longValue)
                .sum();

        if (total != processedEvents) {

            throw new IllegalArgumentException(
                    "Outcome count does not match "
                            + "processed events"
            );
        }
    }

    public long count(ProcessingResult result) {

        return outcomes.getOrDefault(result, 0L);
    }
}