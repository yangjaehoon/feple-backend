package com.feple.feple_backend.timetable.entity;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalTime;

/**
 * 공연 시작·종료 시간. 종료 시간이 공지되지 않았으면 기본 공연 시간으로 계산하고 estimated로 표시한다 —
 * 이미 배포된 앱이 빈 종료 시간을 0시로 읽으므로 종료 시간을 비워 둘 수는 없다.
 */
public record PerformanceTime(LocalTime start, LocalTime end, boolean estimated) {

    public static final int DEFAULT_MINUTES = 40;

    // 이 시간대에 걸친 start→end는 자정을 넘기는 심야 공연으로 간주해 허용한다
    // (예: 23:30 시작 → 00:30 종료). TimetableEntry는 종료일 필드가 없어 festivalDate 하루 안에서
    // wall-clock 시간만으로 심야 여부를 판단한다. 정오 이전에 시작해서 자정을 넘기는 공연은
    // 사실상 없다고 보고, 이보다 이른 시각의 start/end 역전은 입력 실수로 간주해 그대로 거부한다.
    private static final LocalTime OVERNIGHT_START_THRESHOLD = LocalTime.of(12, 0);
    private static final LocalTime OVERNIGHT_END_THRESHOLD = LocalTime.of(6, 0);

    /** @param end 종료 시간이 공지되지 않았으면 null */
    public static PerformanceTime of(LocalTime start, LocalTime end) {
        if (end == null) {
            return new PerformanceTime(start, start.plusMinutes(DEFAULT_MINUTES), true);
        }
        if (!isOvernight(start, end) && !start.isBefore(end)) {
            throw new InvalidRequestException("종료 시간은 시작 시간보다 늦어야 합니다.");
        }
        return new PerformanceTime(start, end, false);
    }

    private static boolean isOvernight(LocalTime start, LocalTime end) {
        return !start.isBefore(OVERNIGHT_START_THRESHOLD) && !end.isAfter(OVERNIGHT_END_THRESHOLD);
    }
}
