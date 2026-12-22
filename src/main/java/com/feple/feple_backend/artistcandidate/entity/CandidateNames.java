package com.feple.feple_backend.artistcandidate.entity;

/** 후보 상세 화면에서 고치는 이름들. aliases는 쉼표로 구분한다. */
public record CandidateNames(String name, String nameEn, String aliases) {}
