package com.finledger.common;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Clamps client paging input so a request can never ask for an unbounded page. */
public final class Paging {
    public static final int MAX_SIZE = 100;

    private Paging() {}

    public static Pageable of(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(0, page), Math.clamp(size, 1, MAX_SIZE), sort);
    }
}
