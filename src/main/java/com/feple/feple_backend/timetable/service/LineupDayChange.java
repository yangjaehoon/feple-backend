package com.feple.feple_backend.timetable.service;

import java.time.LocalDate;

/** 라인업에서 바뀐 출연일 하루. newStage가 null이면 타임테이블의 스테이지는 그대로 둔다. */
public record LineupDayChange(LocalDate previousDate, LocalDate newDate, String newStage) {
}
