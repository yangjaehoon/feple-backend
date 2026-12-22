package com.feple.feple_backend.admin.review;

/** 목록에서 고른 항목들에 한꺼번에 적용할 검수 상태 */
public enum ReviewBulkAction {
    NEEDS_REVIEW("검수 필요로 표시", AdminReviewStatus.NEEDS_REVIEW),
    REVIEWED("검수 완료로 표시", AdminReviewStatus.REVIEWED),
    CLEAR("검수 표시 지우기", null);

    private final String label;
    private final AdminReviewStatus status;

    ReviewBulkAction(String label, AdminReviewStatus status) {
        this.label = label;
        this.status = status;
    }

    public String getLabel() {
        return label;
    }

    /** 바꿀 상태. CLEAR면 null(검수 표시를 지운다). */
    public AdminReviewStatus toStatus() {
        return status;
    }
}
