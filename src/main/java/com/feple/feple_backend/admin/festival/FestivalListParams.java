package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.support.AdminParamDefaults;
import com.feple.feple_backend.admin.support.AdminUrlUtils;

record FestivalListParams(Integer page, String keyword, String tab) {

    static final String TAB_LIST = "list";
    static final String TAB_CHECKLIST = "checklist";

    FestivalListParams {
        page = AdminParamDefaults.pageOrFirst(page);
        keyword = AdminParamDefaults.orEmpty(keyword);
        tab = resolveTab(tab, keyword);
    }

    /** 탭 지정이 없거나 잘못된 값이면 검색 중일 때는 목록 탭, 아니면 체크리스트 탭을 기본으로 연다. */
    private static String resolveTab(String tab, String keyword) {
        if (TAB_LIST.equals(tab) || TAB_CHECKLIST.equals(tab)) return tab;
        return keyword.isBlank() ? TAB_CHECKLIST : TAB_LIST;
    }

    /** 상세 화면의 "목록으로" 링크(returnUrl)에 쓰는 인코딩된 URL. */
    String toListUrl() {
        return AdminUrlUtils.listUrl("/admin/festivals", "page", page, "keyword", keyword, "tab", tab);
    }
}
