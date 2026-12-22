package com.feple.feple_backend.artistcandidate.dto;

import com.feple.feple_backend.global.bulk.BulkResult.Row;

/**
 * 후보 출연 기록 한 건을 저장한 결과. festivalCount는 저장한 뒤 그 후보의 서로 다른 페스티벌 수다.
 * added가 false면 같은 기록이 이미 있어 건너뛰었다.
 */
public record CandidateRecordOutcome(String candidateName, int festivalCount, boolean added) {

    /** 일괄 입력 결과 표의 한 줄. slotDetail은 날짜·시간·스테이지 설명이다(없으면 빈 문자열). */
    public Row toRow(String input, String slotDetail) {
        String current = candidateName + " (현재 " + festivalCount + "회)";
        String suffix = slotDetail.isEmpty() ? "" : " · " + slotDetail;
        return added ? Row.candidate(input, "후보로 저장: " + current + suffix)
                : Row.skipped(input, "이미 저장된 후보 출연 기록입니다: " + current + suffix);
    }
}
