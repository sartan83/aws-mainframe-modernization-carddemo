package com.carddemo.common;

import java.util.List;
import java.util.Objects;

/**
 * Standard paging container for CardDemo list screens (PF7/PF8 forward/backward paging,
 * such as {@code COUSR00C}, {@code COCRDLIC}, {@code COTRN00C}, {@code COPAUS0C}).
 *
 * @param <T> row item type
 */
public record PagingResult<T>(
        List<T> items,
        int pageNumber,
        int pageSize,
        long totalItems,
        boolean hasPrevious,
        boolean hasNext,
        String firstKey,
        String lastKey) {

    public PagingResult {
        Objects.requireNonNull(items, "items must not be null");
        if (pageNumber < 1) {
            throw new IllegalArgumentException("pageNumber must be >= 1: " + pageNumber);
        }
        if (pageSize < 1) {
            throw new IllegalArgumentException("pageSize must be >= 1: " + pageSize);
        }
        if (totalItems < 0) {
            throw new IllegalArgumentException("totalItems must be >= 0: " + totalItems);
        }
        items = List.copyOf(items);
    }

    public static <T> PagingResult<T> of(
            List<T> items,
            int pageNumber,
            int pageSize,
            long totalItems,
            String firstKey,
            String lastKey) {
        boolean hasPrevious = pageNumber > 1;
        boolean hasNext = ((long) pageNumber * pageSize) < totalItems;
        return new PagingResult<>(items, pageNumber, pageSize, totalItems, hasPrevious, hasNext, firstKey, lastKey);
    }

    public static <T> PagingResult<T> empty(int pageSize) {
        return new PagingResult<>(List.of(), 1, pageSize, 0L, false, false, null, null);
    }

    public int totalPages() {
        if (totalItems == 0) {
            return 0;
        }
        return (int) Math.ceil((double) totalItems / pageSize);
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }
}
