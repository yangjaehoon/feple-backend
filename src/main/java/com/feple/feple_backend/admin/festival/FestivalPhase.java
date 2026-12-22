package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.festival.dto.FestivalResponseDto;

/** 관리자 페스티벌 목록의 진행 상태 필터. 기준일은 오늘(한국 시간)이다. */
public enum FestivalPhase {
    UPCOMING("예정"),
    ONGOING("진행 중"),
    ENDED("종료");

    private final String label;

    FestivalPhase(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean matches(FestivalResponseDto festival) {
        return switch (this) {
            case UPCOMING -> festival.isUpcoming();
            case ONGOING -> festival.isOngoing();
            case ENDED -> festival.isEnded();
        };
    }
}
