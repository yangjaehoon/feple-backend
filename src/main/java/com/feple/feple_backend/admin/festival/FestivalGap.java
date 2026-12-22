package com.feple.feple_backend.admin.festival;

/** 관리자 페스티벌 목록에서 거를 수 있는 "빠진 정보" */
public enum FestivalGap {
    NO_LINEUP("라인업 없음"),
    NO_TIMETABLE("타임테이블 없음"),
    NO_TICKET_LINK("예매 링크 없음"),
    NO_COORDINATES("좌표 없음"),
    NO_POSTER("포스터 없음");

    private final String label;

    FestivalGap(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
