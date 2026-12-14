package com.cdms.core.change.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.change.detection.ChangeDecision;
import com.cdms.core.change.detection.ChangeDetectionEngine;
import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.locking.ProductLock;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;

@Service
public class TransactionalProductProcessor {

    private final ProductLock productLock;

    private final ProductSnapshotRepository snapshotRepository;

    private final ProductChangeRepository changeRepository;

    private final ChangeDetectionEngine detectionEngine;

    private final Clock clock;

    public TransactionalProductProcessor(
            ProductLock productLock,
            ProductSnapshotRepository snapshotRepository,
            ProductChangeRepository changeRepository,
            ChangeDetectionEngine detectionEngine,
            Clock clock
    ) {

        this.productLock = productLock;
        this.snapshotRepository = snapshotRepository;
        this.changeRepository = changeRepository;
        this.detectionEngine = detectionEngine;
        this.clock = clock;
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public ProcessingOutcome process(
            ProductEvent event,
            String incomingHash
    ) {

        int productId = event.productId();

        // Step 1: Acquire product-level lock
        productLock.acquire(productId);

        // Step 2: Read latest snapshot
        Optional<ProductSnapshot> currentSnapshot =
                snapshotRepository.findById(productId);

        // Step 3: Evaluate business decision
        ChangeDecision decision = detectionEngine.detect(
                event,
                incomingHash,
                currentSnapshot
        );

        Instant processedAt = Instant.now(clock);

        // Step 4: Persist snapshot when necessary
        if (decision.shouldUpdateSnapshot()) {

            persistSnapshot(
                    event,
                    incomingHash,
                    currentSnapshot,
                    processedAt
            );
        }

        // Step 5: Persist business change history
        if (decision.shouldInsertHistory()) {

            persistChange(
                    event,
                    incomingHash,
                    currentSnapshot,
                    decision.changeType().orElseThrow(),
                    processedAt
            );
        }

        // Step 6: Return processing outcome
        return createOutcome(
                event,
                currentSnapshot,
                decision
        );
    }

    private void persistSnapshot(
            ProductEvent event,
            String incomingHash,
            Optional<ProductSnapshot> currentSnapshot,
            Instant processedAt
    ) {

        Instant createdAt = currentSnapshot
                .map(ProductSnapshot::createdAt)
                .orElse(processedAt);

        ProductSnapshot snapshot =
                new ProductSnapshot(
                        event.productId(),
                        event.sourceVersion(),
                        incomingHash,
                        event.data().product(),
                        event.data().sourceUpdatedAt(),
                        createdAt,
                        processedAt
                );

        if (currentSnapshot.isEmpty()) {

            snapshotRepository.insert(snapshot);

        } else {

            snapshotRepository.update(snapshot);
        }
    }

    private void persistChange(
            ProductEvent event,
            String incomingHash,
            Optional<ProductSnapshot> currentSnapshot,
            ChangeType changeType,
            Instant processedAt
    ) {

        String previousHash = currentSnapshot
                .map(ProductSnapshot::contentHash)
                .orElse(null);

        ProductChange change =
                new ProductChange(
                        event.productId(),
                        event.sourceVersion(),
                        changeType,
                        event.source(),
                        previousHash,
                        incomingHash,
                        event.data().product(),
                        event.data().sourceUpdatedAt(),
                        processedAt
                );

        changeRepository.insert(change);
    }

    private ProcessingOutcome createOutcome(
            ProductEvent event,
            Optional<ProductSnapshot> currentSnapshot,
            ChangeDecision decision
    ) {

        Long previousVersion = currentSnapshot
                .map(ProductSnapshot::sourceVersion)
                .orElse(null);

        long currentVersion =
                decision.shouldUpdateSnapshot()
                        ? event.sourceVersion()
                        : currentSnapshot
                                .orElseThrow()
                                .sourceVersion();

        return new ProcessingOutcome(
                event.productId(),
                event.sourceVersion(),
                previousVersion,
                currentVersion,
                decision.result()
        );
    }
}