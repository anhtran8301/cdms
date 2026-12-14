package com.cdms.core.change.query;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class PageQueryTest {

    @Test
    void shouldCalculateOffset() {

        var query = new PageQuery(3, 20);

        assertEquals(60L, query.offset());
        assertEquals(21, query.fetchLimit());
    }

    @Test
    void shouldAvoidIntegerOverflow() {

        var query = new PageQuery(
                Integer.MAX_VALUE,
                100
        );

        assertEquals(
                214748364700L,
                query.offset()
        );
    }

    @Test
    void shouldRejectNegativePageIndex() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new PageQuery(-1, 20)
        );
    }

    @Test
    void shouldRejectZeroPageSize() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new PageQuery(0, 0)
        );
    }

    @Test
    void shouldRejectExcessivePageSize() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new PageQuery(0, 101)
        );
    }

    @Test
    void shouldDetectNextPage() {

        var response = PageResponse.from(
                List.of(1, 2, 3),
                new PageQuery(0, 2)
        );

        assertEquals(
                List.of(1, 2),
                response.items()
        );

        assertTrue(response.hasNext());
    }

    @Test
    void shouldDetectLastPage() {

        var response = PageResponse.from(
                List.of(1, 2),
                new PageQuery(0, 2)
        );

        assertFalse(response.hasNext());

        assertEquals(2, response.items().size());
    }

    @Test
    void shouldSupportEmptyPage() {

        var response = PageResponse.from(
                List.of(),
                new PageQuery(100, 20)
        );

        assertTrue(response.items().isEmpty());
        assertFalse(response.hasNext());
    }
}