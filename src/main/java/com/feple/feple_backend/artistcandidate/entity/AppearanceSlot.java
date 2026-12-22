package com.feple.feple_backend.artistcandidate.entity;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 출연 기록을 구별하는 값 — 같은 페스티벌·날짜·시작 시간이면 같은 기록이다(record의 equals로 비교).
 * 라인업으로 입력한 기록은 시작 시간이 없고, 날짜 미정이면 날짜도 없다. null끼리는 같다고 본다.
 */
public record AppearanceSlot(Long festivalId, LocalDate date, LocalTime startTime) {}
