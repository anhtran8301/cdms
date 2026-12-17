package com.cdms.core.ingestion.scheduler;

public record PollingSummary(

        int pagesFetched,

        long productsFetched,

        long newlyAccepted,

        long duplicateSubmissions,

        long durationMs

) {

    public PollingSummary {

        if (pagesFetched < 0
                || productsFetched < 0
                || newlyAccepted < 0
                || duplicateSubmissions < 0
                || durationMs < 0) {

            throw new IllegalArgumentException(
                    "Polling counters must not be negative"
            );
        }

        if (newlyAccepted + duplicateSubmissions
                != productsFetched) {

            throw new IllegalArgumentException(
                    "Submission count does not match "
                            + "fetched product count"
            );
        }
    }

    public long totalSubmitted() {

        return newlyAccepted + duplicateSubmissions;
    }
}