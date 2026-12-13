package com.cdms.core.change.domain;

import java.util.Objects;

public record ProcessingOutcome(

        int productId,

        long incomingVersion,

        Long previousVersion,

        long currentVersion,

        ProcessingResult result

) {

    public ProcessingOutcome {

        Objects.requireNonNull(result);

        if (productId <= 0
                || incomingVersion <= 0
                || currentVersion <= 0) {

            throw new IllegalArgumentException(
                    "Invalid processing outcome"
            );
        }

        if (previousVersion != null
                && previousVersion <= 0) {

            throw new IllegalArgumentException(
                    "Invalid previous version"
            );
        }
    }
}