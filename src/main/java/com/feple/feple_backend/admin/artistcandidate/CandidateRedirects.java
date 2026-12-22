package com.feple.feple_backend.admin.artistcandidate;

/** 후보 아티스트 화면으로 돌아가는 redirect 문자열 — 아티스트 등록 폼도 등록을 마치면 후보 상세로 돌아온다. */
public final class CandidateRedirects {

    public static final String BASE = "/admin/artist-candidates";

    private CandidateRedirects() {}

    public static String list() {
        return "redirect:" + BASE;
    }

    public static String detail(Long candidateId) {
        return "redirect:" + BASE + "/" + candidateId;
    }
}
