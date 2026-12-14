package com.cdms.core.ingestion.scheduler;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties(prefix = "cdms.polling")
public record InventoryPollingProperties(

        boolean enabled,

        @NotNull
        Duration fixedDelay,

        @NotNull
        Duration initialDelay,

        @Min(1)
        int maxPages

) {

    public InventoryPollingProperties {

        if (fixedDelay == null
                || fixedDelay.isZero()
                || fixedDelay.isNegative()) {

            throw new IllegalArgumentException(
                    "Polling fixed delay must be positive"
            );
        }

        if (initialDelay == null
                || initialDelay.isNegative()) {

            throw new IllegalArgumentException(
                    "Polling initial delay must not be negative"
            );
        }
    }
}