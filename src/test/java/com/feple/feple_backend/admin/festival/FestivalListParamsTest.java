package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FestivalListParamsTest {

    @Test
    void null_음수는_정규화된다() {
        FestivalListParams params = new FestivalListParams(-2, null, null, null, null);

        assertThat(params.page()).isZero();
        assertThat(params.keyword()).isEmpty();
    }

    @Test
    void toListUrl_빈_키워드는_생략하고_탭은_유지한다() {
        assertThat(new FestivalListParams(0, "  ", "list", null, null).toListUrl())
                .isEqualTo("/admin/festivals?page=0&tab=list");
    }

    @Test
    void toListUrl_한글_키워드는_인코딩된다() {
        String url = new FestivalListParams(1, "펜타포트", "list", null, null).toListUrl();

        assertThat(url).startsWith("/admin/festivals?page=1&keyword=").doesNotContain("펜타포트");
    }

    @Test
    void 탭을_지정하지_않으면_검색_여부로_기본_탭을_정한다() {
        assertThat(new FestivalListParams(0, "", null, null, null).tab()).isEqualTo("checklist");
        assertThat(new FestivalListParams(0, "펜타포트", null, null, null).tab()).isEqualTo("list");
    }

    @Test
    void 지정한_탭은_유지되고_알_수_없는_탭은_기본_탭으로_바뀐다() {
        assertThat(new FestivalListParams(1, "", "list", null, null).tab()).isEqualTo("list");
        assertThat(new FestivalListParams(0, "펜타포트", "checklist", null, null).tab()).isEqualTo("checklist");
        assertThat(new FestivalListParams(0, "", "unknown", null, null).tab()).isEqualTo("checklist");
    }

    @Test
    void 알_수_없는_필터_값은_오류_대신_무시한다() {
        FestivalListParams params = new FestivalListParams(0, "", null, "SOON", "NO_TICKET");

        assertThat(params.phaseFilter()).isNull();
        assertThat(params.gapFilter()).isNull();
        assertThat(params.tab()).isEqualTo("checklist");
    }

    @Test
    void 필터가_있으면_목록_탭을_열고_돌아갈_주소와_페이지_링크에_필터를_남긴다() {
        FestivalListParams params = new FestivalListParams(1, "", null, "UPCOMING", "NO_TIMETABLE");

        assertThat(params.phaseFilter()).isEqualTo(FestivalPhase.UPCOMING);
        assertThat(params.gapFilter()).isEqualTo(FestivalGap.NO_TIMETABLE);
        assertThat(params.toListUrl()).isEqualTo("/admin/festivals?page=1&tab=list&phase=UPCOMING&gap=NO_TIMETABLE");
        assertThat(params.pageParams()).isEqualTo("tab=list&phase=UPCOMING&gap=NO_TIMETABLE");
    }
}
