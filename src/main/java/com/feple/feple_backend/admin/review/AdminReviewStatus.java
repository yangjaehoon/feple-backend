package com.feple.feple_backend.admin.review;

public enum AdminReviewStatus {
    NEEDS_REVIEW("검수 필요"),
    REVIEWED("검수 완료");

    private final String label;

    AdminReviewStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
