package com.feple.feple_backend.admin.review;

import java.time.LocalDateTime;

/**
 * 검수 모아 보기 화면의 한 줄.
 *
 * @param title    대상 이름(페스티벌 제목, 셋리스트면 아티스트 이름)
 * @param subtitle 보조 정보(페스티벌 기간, 셋리스트면 페스티벌 제목)
 * @param link     확인하러 갈 관리자 화면 경로
 */
public record ReviewQueueItem(Long targetId, String title, String subtitle, String link,
                              AdminReviewDto review, LocalDateTime updatedAt) {}
