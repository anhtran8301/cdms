package com.cdms.core.inbox.application;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.dao.DataAccessResourceFailureException;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.hashing.ProductContentHasher;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmission;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.inbox.persistence.InboxRepository;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

class InboxSubmissionServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-15T07:00:00Z");

    private static final String HASH =
            "a".repeat(64);

    private final InboxRepository repository =
            mock(InboxRepository.class);

    private final ProductContentHasher hasher =
            mock(ProductContentHasher.class);

    private final Validator validator =
            mock(Validator.class);

    private final InboxSubmissionService service =
            new InboxSubmissionService(
                    repository,
                    hasher,
                    validator
            );

    @Test
    void shouldAcceptNewEvent() {

        var event = event();

        prepareValidEvent(event);

        var expected = new InboxSubmissionResult(
                1L,
                true,
                InboxStatus.PENDING
        );

        when(repository.submit(any()))
                .thenReturn(expected);

        assertEquals(
                expected,
                service.submit(event)
        );
    }

    @Test
    void shouldReturnExistingSubmission() {

        var event = event();

        prepareValidEvent(event);

        var expected = new InboxSubmissionResult(
                1L,
                false,
                InboxStatus.COMPLETED
        );

        when(repository.submit(any()))
                .thenReturn(expected);

        assertEquals(
                expected,
                service.submit(event)
        );
    }

    @Test
    void shouldSubmitCalculatedCanonicalHash() {

        var event = event();

        prepareValidEvent(event);

        when(repository.submit(any()))
                .thenReturn(
                        new InboxSubmissionResult(
                                1L,
                                true,
                                InboxStatus.PENDING
                        )
                );

        service.submit(event);

        var captor = ArgumentCaptor.forClass(
                InboxSubmission.class
        );

        verify(repository).submit(
                captor.capture()
        );

        assertEquals(
                event,
                captor.getValue().event()
        );

        assertEquals(
                HASH,
                captor.getValue().contentHash()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRejectInvalidProductBeforePersistence() {

        var event = event();

        ConstraintViolation<VersionedProductDto> violation =
                mock(ConstraintViolation.class);

        when(validator.validate(event.data()))
                .thenReturn(Set.of(violation));

        assertThrows(
                ConstraintViolationException.class,
                () -> service.submit(event)
        );

        verifyNoInteractions(
                hasher,
                repository
        );
    }

    @Test
    void shouldNotPersistWhenHashingFails() {

        var event = event();

        when(validator.validate(event.data()))
                .thenReturn(Set.of());

        when(hasher.hash(event.data().product()))
                .thenThrow(
                        new IllegalStateException(
                                "Hashing failed"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                () -> service.submit(event)
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldPropagateDatabaseFailure() {

        var event = event();

        prepareValidEvent(event);

        when(repository.submit(any()))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        assertThrows(
                DataAccessResourceFailureException.class,
                () -> service.submit(event)
        );
    }

    @Test
    void shouldRejectNullEvent() {

        assertThrows(
                NullPointerException.class,
                () -> service.submit(null)
        );

        verifyNoInteractions(
                validator,
                hasher,
                repository
        );
    }

    private void prepareValidEvent(
            ProductEvent event
    ) {

        when(validator.validate(event.data()))
                .thenReturn(Set.of());

        when(hasher.hash(event.data().product()))
                .thenReturn(HASH);
    }

    private ProductEvent event() {

        var product = new ProductDto(
                1,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                "Green",
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );

        return new ProductEvent(
                IngestionSource.WEBHOOK,
                new VersionedProductDto(
                        13L,
                        NOW,
                        product
                ),
                NOW
        );
    }
}