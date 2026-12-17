package com.cdms.core.inbox.config;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties(prefix = "cdms.inbox.worker")
public record InboxWorkerProperties(

        boolean enabled,

        @Min(1)
        @Max(16)
        int workerCount,

        @NotNull
        Duration initialDelay,

        @NotNull
        Duration pollInterval,

        @Min(1)
        @Max(1000)
        int maxEventsPerCycle,

        @NotNull
        Duration shutdownTimeout

) {

    public InboxWorkerProperties {

        Objects.requireNonNull(initialDelay);
        Objects.requireNonNull(pollInterval);
        Objects.requireNonNull(shutdownTimeout);

        if (workerCount < 1 || workerCount > 16) {

            throw new IllegalArgumentException(
                    "Worker count must be between 1 and 16"
            );
        }

        if (initialDelay.isNegative()) {

            throw new IllegalArgumentException(
                    "Initial delay must not be negative"
            );
        }

        if (pollInterval.toMillis() < 1) {

            throw new IllegalArgumentException(
                    "Poll interval must be at least 1 millisecond"
            );
        }

        if (maxEventsPerCycle < 1
                || maxEventsPerCycle > 1000) {

            throw new IllegalArgumentException(
                    "Max events per cycle must be "
                            + "between 1 and 1000"
            );
        }

        if (shutdownTimeout.toMillis() < 1) {

            throw new IllegalArgumentException(
                    "Shutdown timeout must be at least "
                            + "1 millisecond"
            );
        }
    }
}