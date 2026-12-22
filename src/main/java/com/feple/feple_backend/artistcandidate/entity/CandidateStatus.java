package com.feple.feple_backend.artistcandidate.entity;

public enum CandidateStatus {
    PENDING("후보"),
    REGISTERED("등록 완료"),
    IGNORED("제외");

    private final String label;

    CandidateStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
