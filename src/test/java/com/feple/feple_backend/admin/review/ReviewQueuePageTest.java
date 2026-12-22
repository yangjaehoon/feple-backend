package com.feple.feple_backend.admin.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.ui.ExtendedModelMap;

@ExtendWith(MockitoExtension.class)
class ReviewQueuePageTest {

    @Mock AdminReviewQueueService adminReviewQueueService;
    @InjectMocks ReviewQueuePage page;

    @BeforeEach
    void setUp() {
        Map<AdminReviewTarget, Long> counts = new EnumMap<>(AdminReviewTarget.class);
        for (AdminReviewTarget target : AdminReviewTarget.values()) counts.put(target, 2L);
        given(adminReviewQueueService.countByTarget(AdminReviewStatus.NEEDS_REVIEW)).willReturn(counts);
        given(adminReviewQueueService.getItems(AdminReviewTarget.LINEUP, AdminReviewStatus.NEEDS_REVIEW))
                .willReturn(List.of());
    }

    @SuppressWarnings("unchecked")
    private List<ReviewQueueTab> tabsFor(String... authorities) {
        ExtendedModelMap model = new ExtendedModelMap();
        page.render(new ReviewQueuePage.Request(AdminReviewTarget.LINEUP, AdminReviewStatus.NEEDS_REVIEW, 0),
                new TestingAuthenticationToken("admin", null, authorities), model);
        return (List<ReviewQueueTab>) model.get("tabs");
    }

    @Test
    void 페스티벌_권한만_있으면_셋리스트와_아티스트_탭을_보여주지_않는다() {
        assertThat(tabsFor("PERM_FESTIVALS_READ")).extracting(ReviewQueueTab::label)
                .containsExactly("페스티벌 정보", "라인업·타임테이블");
    }

    @Test
    void 두_권한이_모두_있으면_모든_탭을_보여주고_아티스트는_아티스트_목록으로_보낸다() {
        List<ReviewQueueTab> tabs = tabsFor("PERM_FESTIVALS_READ", "PERM_ARTISTS_READ");

        assertThat(tabs).extracting(ReviewQueueTab::label)
                .containsExactly("페스티벌 정보", "라인업·타임테이블", "셋리스트", "아티스트");
        assertThat(tabs.get(1).active()).isTrue();
        assertThat(tabs.get(3).href()).isEqualTo("/admin/artists?gap=NEEDS_REVIEW");
        assertThat(tabs.get(3).external()).isTrue();
    }
}
