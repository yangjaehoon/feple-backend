package com.feple.feple_backend.global.bulk;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/** 일괄 입력 줄의 날짜 칸. 타임테이블·라인업 입력이 같은 형식과 같은 안내 문구를 쓴다. */
public final class FestivalDateField {

    // 2026-08-07, 2026.8.7, 2026/8/7을 모두 받는다. STRICT라 2월 30일처럼 없는 날짜는 거부한다.
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("u-M-d").withResolverStyle(ResolverStyle.STRICT);

    private FestivalDateField() {}

    /** start·end는 페스티벌 기간이며 정해지지 않았으면 null이다. 기간 밖의 날짜는 거부한다. */
    public static LocalDate parse(String text, LocalDate start, LocalDate end) {
        LocalDate date;
        try {
            date = LocalDate.parse(text.replaceAll("[./]", "-"), DATE);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("날짜는 2026-08-07 형식으로 입력해주세요: " + text);
        }
        requireWithinPeriod(date, start, end, text);
        return date;
    }

    /**
     * 날짜가 페스티벌 기간(start~end, 정해지지 않은 쪽은 제한 없음) 안인지 확인한다. 앱은 기간 안의 날짜만
     * 탭으로 그리므로 기간 밖에 저장된 공연은 어디에도 보이지 않는다. shownText는 안내 문구에 보일 입력값이다.
     */
    public static void requireWithinPeriod(LocalDate date, LocalDate start, LocalDate end, String shownText) {
        boolean beforeStart = start != null && date.isBefore(start);
        boolean afterEnd = end != null && date.isAfter(end);
        if (beforeStart || afterEnd) {
            throw new InvalidRequestException("페스티벌 기간이 아닌 날짜입니다: " + shownText);
        }
    }
}
