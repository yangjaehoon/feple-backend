package com.feple.feple_backend.timetable.dto;

import java.time.LocalDate;
import java.time.LocalTime;

/** 종료 시간을 몰라 기본 공연 시간으로 계산해 둔("종료 추정") 공연 한 줄 — 관리자 모아 보기용. */
public record EstimatedEndEntry(
        Long festivalId,
        String festivalTitle,
        LocalDate festivalEndDate,
        LocalDate date,
        String stageName,
        String artistName,
        LocalTime startTime,
        LocalTime endTime) {

    /** 페스티벌이 이미 끝났는지(끝난 날짜를 모르면 끝나지 않은 것으로 본다). */
    public boolean isFestivalEndedBefore(LocalDate today) {
        return festivalEndDate != null && festivalEndDate.isBefore(today);
    }
}
