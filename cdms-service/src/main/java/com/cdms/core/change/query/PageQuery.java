package com.cdms.core.change.query;

public record PageQuery(
        int pageIndex,
        int pageSize
) {

    public static final int MAX_PAGE_SIZE = 100;

    public PageQuery {

        if (pageIndex < 0) {
            throw new IllegalArgumentException(
                    "Page index must not be negative"
            );
        }

        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }
    }

    public long offset() {
        return (long) pageIndex * pageSize;
    }

    public int fetchLimit() {
        return pageSize + 1;
    }
}