package com.feple.feple_backend.artistcandidate.dto;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 일괄 입력 한 줄에서 읽은 출연 정보. 라인업 입력이면 시간·스테이지가 없고, 날짜 미정이면 date도 없다.
 * endTimeEstimated는 종료 시간을 비워 기본 공연 시간으로 계산했다는 뜻이다.
 */
public record AppearanceFields(LocalDate date, String stageName, LocalTime startTime, LocalTime endTime,
                               boolean endTimeEstimated, String sourceUrl) {

    public static AppearanceFields lineup(LocalDate date, String sourceUrl) {
        return new AppearanceFields(date, null, null, null, false, sourceUrl);
    }
}
