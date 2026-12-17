package com.cdms.core.inbox.config;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

class InboxWorkerPropertiesTest {

    @Test
    void shouldAcceptValidConfiguration() {

        var properties = create(
                4,
                Duration.ZERO,
                Duration.ofSeconds(1),
                25,
                Duration.ofSeconds(30)
        );

        assertEquals(4, properties.workerCount());

        assertEquals(
                25,
                properties.maxEventsPerCycle()
        );
    }

    @Test
    void shouldRejectInvalidWorkerCount() {

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        0,
                        Duration.ZERO,
                        Duration.ofSeconds(1),
                        25,
                        Duration.ofSeconds(30)
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        17,
                        Duration.ZERO,
                        Duration.ofSeconds(1),
                        25,
                        Duration.ofSeconds(30)
                )
        );
    }

    @Test
    void shouldRejectNegativeInitialDelay() {

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        4,
                        Duration.ofSeconds(-1),
                        Duration.ofSeconds(1),
                        25,
                        Duration.ofSeconds(30)
                )
        );
    }

    @Test
    void shouldRejectZeroPollInterval() {

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        4,
                        Duration.ZERO,
                        Duration.ZERO,
                        25,
                        Duration.ofSeconds(30)
                )
        );
    }

    @Test
    void shouldRejectInvalidBatchSize() {

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        4,
                        Duration.ZERO,
                        Duration.ofSeconds(1),
                        0,
                        Duration.ofSeconds(30)
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        4,
                        Duration.ZERO,
                        Duration.ofSeconds(1),
                        1001,
                        Duration.ofSeconds(30)
                )
        );
    }

    @Test
    void shouldRejectZeroShutdownTimeout() {

        assertThrows(
                IllegalArgumentException.class,

                () -> create(
                        4,
                        Duration.ZERO,
                        Duration.ofSeconds(1),
                        25,
                        Duration.ZERO
                )
        );
    }

    private InboxWorkerProperties create(
            int workers,
            Duration initialDelay,
            Duration pollInterval,
            int batchSize,
            Duration shutdownTimeout
    ) {

        return new InboxWorkerProperties(
                false,
                workers,
                initialDelay,
                pollInterval,
                batchSize,
                shutdownTimeout
        );
    }
}