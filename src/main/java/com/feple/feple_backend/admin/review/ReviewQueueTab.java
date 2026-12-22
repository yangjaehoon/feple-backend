package com.feple.feple_backend.admin.review;

/** 검수 모아 보기의 탭 하나. external이면 다른 화면(아티스트 목록)으로 이동한다. */
public record ReviewQueueTab(String label, long count, String href, boolean active, boolean external) {}
