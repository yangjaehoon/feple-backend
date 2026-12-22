package com.feple.feple_backend.artistcandidate.dto;

import com.feple.feple_backend.artistcandidate.entity.CandidateStatus;

/**
 * 후보 목록 조건. status가 null이면 모든 상태, minCount는 최소 출연 페스티벌 수(0이면 제한 없음),
 * keyword는 이름·영문명·별명에서 찾는다.
 */
public record CandidateListQuery(CandidateStatus status, int minCount, String keyword) {}
