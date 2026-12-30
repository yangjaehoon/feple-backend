package com.feple.feple_backend.admin.artistcandidate;

import java.util.List;

/**
 * 후보 일괄 작업 폼. ids는 목록에서 고른 후보 id들이다 — 예: ids=1&ids=2&action=DELETE.
 * 없거나 건너뛴 후보가 있으면 고른 수와 바뀐 수가 다를 수 있다.
 */
public record CandidateBulkForm(List<Long> ids, CandidateBulkAction action) {

    int selectedCount() {
        return ids == null ? 0 : (int) ids.stream().distinct().count();
    }
}
