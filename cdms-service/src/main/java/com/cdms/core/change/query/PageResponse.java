package com.cdms.core.change.query;

import java.util.List;

public record PageResponse<T>(
        List<T> items,
        int pageIndex,
        int pageSize,
        boolean hasNext
) {

    public PageResponse {
        items = List.copyOf(items);
    }

    public static <T> PageResponse<T> from(
            List<T> fetched,
            PageQuery query
    ) {

        boolean hasNext =
                fetched.size() > query.pageSize();

        List<T> items = hasNext
                ? fetched.subList(0, query.pageSize())
                : fetched;

        return new PageResponse<>(
                items,
                query.pageIndex(),
                query.pageSize(),
                hasNext
        );
    }
}