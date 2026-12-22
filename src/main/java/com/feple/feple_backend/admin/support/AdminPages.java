package com.feple.feple_backend.admin.support;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** 이미 메모리에 올린 목록을 관리자 화면용 페이지로 자른다. 범위를 넘는 페이지는 마지막 페이지로 맞춘다. */
public final class AdminPages {

    private AdminPages() {}

    public static <T> Page<T> slice(List<T> items, int requestedPage, int pageSize) {
        int lastPage = Math.max(0, (items.size() - 1) / pageSize);
        int page = Math.min(Math.max(requestedPage, 0), lastPage);
        int start = page * pageSize;
        int end = Math.min(start + pageSize, items.size());
        return new PageImpl<>(items.subList(start, end), PageRequest.of(page, pageSize), items.size());
    }
}
