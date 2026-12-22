package com.feple.feple_backend.timetable.dto;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * "한 번에 입력" 한 건 — 그때 저장한 공연 수. inputAt이 그 입력 건을 가리키는 값이다.
 * 관리자 타임테이블 카드의 "입력 건 취소"가 고를 목록으로 쓴다.
 */
public record TimetableInputBatch(LocalDateTime inputAt, long entryCount) {

    private static final DateTimeFormatter LABEL_FORMAT = DateTimeFormatter.ofPattern("M월 d일 HH:mm:ss");

    public String label() {
        return inputAt.format(LABEL_FORMAT) + " 입력 · 공연 " + entryCount + "개";
    }

    /** 폼으로 주고받는 값(ISO-8601). parseValue로 다시 읽는다. */
    public String value() {
        return inputAt.toString();
    }

    public static LocalDateTime parseValue(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidRequestException("취소할 입력 건을 골라주세요.");
        }
        try {
            return LocalDateTime.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("입력 건을 찾지 못했습니다. 화면을 새로 고친 뒤 다시 골라주세요.");
        }
    }
}
