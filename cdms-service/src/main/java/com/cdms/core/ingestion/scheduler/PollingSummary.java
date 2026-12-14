package com.cdms.core.ingestion.scheduler;

import java.util.Map;

import com.cdms.core.change.domain.ProcessingResult;

public record PollingSummary(

        int pagesFetched,

        long productsProcessed,

        Map<ProcessingResult, Long> results,

        long durationMs

) {

    public PollingSummary {

        results = Map.copyOf(results);
    }

    public long count(ProcessingResult result) {

        return results.getOrDefault(
                result,
                0L
        );
    }
}