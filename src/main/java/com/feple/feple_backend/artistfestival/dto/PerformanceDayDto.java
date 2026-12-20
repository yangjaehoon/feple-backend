package com.feple.feple_backend.artistfestival.dto;

/** 출연일 하루. timetabled는 그 날짜에 타임테이블 항목이 있어 관리자 화면에서 삭제할 수 없음을 뜻한다. */
public record PerformanceDayDto(String date, String stageName, boolean timetabled) {
}
