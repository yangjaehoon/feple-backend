package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.support.AdminParamDefaults;
import com.feple.feple_backend.admin.support.AdminUrlUtils;
import java.util.Arrays;

/**
 * 페스티벌 목록 화면 요청. phase(예정·진행 중·종료)와 gap(빠진 정보)은 목록 탭의 필터다.
 * ?tab=list&amp;phase=UPCOMING&amp;gap=NO_TIMETABLE 처럼 URL로도 바로 열 수 있다. 직접 입력하거나 오래된 북마크의
 * 값이 잘못돼도 오류 대신 그 필터만 무시하도록 문자열로 받아 phaseFilter()/gapFilter()에서 해석한다.
 */
record FestivalListParams(Integer page, String keyword, String tab, String phase, String gap) {

    static final String TAB_LIST = "list";
    static final String TAB_CHECKLIST = "checklist";

    FestivalListParams {
        page = AdminParamDefaults.pageOrFirst(page);
        keyword = AdminParamDefaults.orEmpty(keyword);
        phase = parse(FestivalPhase.class, phase);
        gap = parse(FestivalGap.class, gap);
        tab = resolveTab(tab, keyword, phase != null || gap != null);
    }

    // 알 수 없는 값은 null(필터 없음)로 바꾼다
    private static <E extends Enum<E>> String parse(Class<E> type, String value) {
        if (value == null) return null;
        return Arrays.stream(type.getEnumConstants()).map(Enum::name).filter(value::equals).findFirst().orElse(null);
    }

    FestivalPhase phaseFilter() {
        return phase == null ? null : FestivalPhase.valueOf(phase);
    }

    FestivalGap gapFilter() {
        return gap == null ? null : FestivalGap.valueOf(gap);
    }

    /**
     * 탭 지정이 없거나 잘못된 값이면 검색·필터 중일 때는 목록 탭, 아니면 체크리스트 탭을 기본으로 연다.
     */
    private static String resolveTab(String tab, String keyword, boolean filtered) {
        if (TAB_LIST.equals(tab) || TAB_CHECKLIST.equals(tab)) return tab;
        return keyword.isBlank() && !filtered ? TAB_CHECKLIST : TAB_LIST;
    }

    /** 진행 상태·빠진 정보 필터가 걸려 있는지 — 걸려 있으면 전체를 읽어 걸러낸 뒤 페이지로 자른다 */
    boolean hasFilter() {
        return phase != null || gap != null;
    }

    /** 상세 화면의 "목록으로" 링크(returnUrl)에 쓰는 인코딩된 URL. */
    String toListUrl() {
        return AdminUrlUtils.listUrl("/admin/festivals",
                "page", page, "keyword", keyword, "tab", tab, "phase", phase, "gap", gap);
    }

    /** 목록 페이지 이동 링크에 붙일 쿼리스트링(page 제외, 인코딩됨) */
    String pageParams() {
        return AdminUrlUtils.buildQueryString("tab", TAB_LIST, "keyword", keyword, "phase", phase, "gap", gap);
    }
}
