package com.feple.feple_backend.admin.artist;

/**
 * 아티스트 신청/미매칭 제안/후보 아티스트 목록의 "아티스트 등록" 링크를 타고 생성 폼에 들어온 경우의 출처 참조.
 * 모두 선택적(null 가능)이며, 생성 성공 시 해당 출처를 자동으로 해소하는 데 쓰인다. candidateId가 있으면
 * 후보의 출연 기록을 새 아티스트의 라인업·타임테이블로 옮긴다.
 */
record SuggestionRefs(Long suggestionId, Long unmatchedSuggestionId, Long candidateId) {}
