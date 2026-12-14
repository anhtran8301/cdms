package com.cdms.core.change.detection;

import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.domain.ProductSnapshot;

@Component
public class ChangeDetectionEngine {

    public ChangeDecision detect(
            ProductEvent event,
            String incomingHash,
            Optional<ProductSnapshot> currentSnapshot
    ) {

        Objects.requireNonNull(event);
        Objects.requireNonNull(incomingHash);
        Objects.requireNonNull(currentSnapshot);

        validateHash(incomingHash);

        if (currentSnapshot.isEmpty()) {

            return new ChangeDecision(
                    ProcessingResult.NEW
            );
        }

        ProductSnapshot snapshot =
                currentSnapshot.orElseThrow();

        validateProductIdentity(event, snapshot);

        long incomingVersion =
                event.sourceVersion();

        long currentVersion =
                snapshot.sourceVersion();

        if (incomingVersion < currentVersion) {

            return new ChangeDecision(
                    ProcessingResult.STALE
            );
        }

        boolean sameContent =
                snapshot.contentHash().equals(incomingHash);

        if (incomingVersion == currentVersion) {

            return new ChangeDecision(
                    sameContent
                            ? ProcessingResult.DUPLICATE
                            : ProcessingResult.CONFLICT
            );
        }

        return new ChangeDecision(
                sameContent
                        ? ProcessingResult.NO_CHANGE
                        : ProcessingResult.UPDATED
        );
    }

    private void validateProductIdentity(
            ProductEvent event,
            ProductSnapshot snapshot
    ) {

        if (event.productId() != snapshot.productId()) {

            throw new IllegalArgumentException(
                    "Event and snapshot product IDs must match"
            );
        }
    }

    private void validateHash(String hash) {

        if (!hash.matches("[0-9a-f]{64}")) {

            throw new IllegalArgumentException(
                    "Invalid SHA-256 content hash"
            );
        }
    }
}