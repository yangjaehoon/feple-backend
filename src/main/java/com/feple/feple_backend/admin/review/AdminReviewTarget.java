package com.feple.feple_backend.admin.review;

/** 출처·검수 상태를 붙일 수 있는 대상. 괄호 안은 targetId가 가리키는 엔티티. */
public enum AdminReviewTarget {
    /** 아티스트 정보 (Artist) */
    ARTIST("아티스트"),
    /** 페스티벌 기본 정보 (Festival) */
    FESTIVAL("페스티벌 정보"),
    /** 페스티벌의 라인업·타임테이블 (Festival) */
    LINEUP("라인업·타임테이블"),
    /** 한 아티스트의 한 페스티벌 셋리스트 (ArtistFestival) */
    SETLIST("셋리스트");

    private final String label;

    AdminReviewTarget(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
