package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FestivalListParamsTest {

    @Test
    void null_음수는_정규화된다() {
        FestivalListParams params = new FestivalListParams(-2, null, null);

        assertThat(params.page()).isZero();
        assertThat(params.keyword()).isEmpty();
    }

    @Test
    void toListUrl_빈_키워드는_생략하고_탭은_유지한다() {
        assertThat(new FestivalListParams(0, "  ", "list").toListUrl())
                .isEqualTo("/admin/festivals?page=0&tab=list");
    }

    @Test
    void toListUrl_한글_키워드는_인코딩된다() {
        String url = new FestivalListParams(1, "펜타포트", "list").toListUrl();

        assertThat(url).startsWith("/admin/festivals?page=1&keyword=").doesNotContain("펜타포트");
    }

    @Test
    void 탭을_지정하지_않으면_검색_여부로_기본_탭을_정한다() {
        assertThat(new FestivalListParams(0, "", null).tab()).isEqualTo("checklist");
        assertThat(new FestivalListParams(0, "펜타포트", null).tab()).isEqualTo("list");
    }

    @Test
    void 지정한_탭은_유지되고_알_수_없는_탭은_기본_탭으로_바뀐다() {
        assertThat(new FestivalListParams(1, "", "list").tab()).isEqualTo("list");
        assertThat(new FestivalListParams(0, "펜타포트", "checklist").tab()).isEqualTo("checklist");
        assertThat(new FestivalListParams(0, "", "unknown").tab()).isEqualTo("checklist");
    }
}
