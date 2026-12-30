package com.feple.feple_backend.admin.artistcandidate;

/** 후보 목록에서 고른 후보들에 한꺼번에 적용하는 작업 */
public enum CandidateBulkAction {
    IGNORE("후보에서 제외"),
    DELETE("삭제");

    private final String label;

    CandidateBulkAction(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
