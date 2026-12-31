package com.feple.feple_backend.admin.scraper;

import java.util.List;

public record ScraperApplyRequestDto(
    String title,
    String titleEn,
    String description,
    String location,
    String startDate,
    String endDate,
    String region,
    List<String> genres,
    // 저장 전 확인 내용(중복·긴 기간)을 관리자가 보고 그래도 등록한다고 했는지 — 일반 등록 화면과 같은 규칙
    boolean confirmWarnings
) {}
