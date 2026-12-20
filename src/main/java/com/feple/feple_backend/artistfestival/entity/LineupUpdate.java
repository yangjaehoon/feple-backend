package com.feple.feple_backend.artistfestival.entity;

import java.time.LocalDate;

/**
 * 출연일 하루의 스테이지·날짜 변경.
 *
 * @param stageName    스테이지명. 빈 문자열("미지정" 선택)은 null로 정규화된다.
 * @param date         출연일. null이면 날짜 미정.
 * @param previousDate 이미 등록된 출연일을 수정하는 경우 원래 날짜, 새로 추가하는 경우 null.
 */
public record LineupUpdate(String stageName, LocalDate date, LocalDate previousDate) {

    public LineupUpdate {
        stageName = (stageName != null && !stageName.isBlank()) ? stageName : null;
    }

    public LineupUpdate(String stageName, LocalDate date) {
        this(stageName, date, null);
    }
}
