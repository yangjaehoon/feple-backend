package com.feple.feple_backend.admin.review;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class AdminReviewControllerTest {

    @Mock AdminReviewQueueService adminReviewQueueService;
    @Mock ReviewBulkUpdater reviewBulkUpdater;
    @Mock ReviewQueuePage reviewQueuePage;

    @InjectMocks AdminReviewController controller;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void 탭을_고르지_않으면_항목이_있는_첫_종류를_보여준다() throws Exception {
        Map<AdminReviewTarget, Long> counts = new EnumMap<>(AdminReviewTarget.class);
        counts.put(AdminReviewTarget.FESTIVAL, 0L);
        counts.put(AdminReviewTarget.LINEUP, 3L);
        given(adminReviewQueueService.countByTarget(AdminReviewStatus.NEEDS_REVIEW)).willReturn(counts);
        given(reviewQueuePage.render(eq(new ReviewQueuePage.Request(AdminReviewTarget.LINEUP,
                AdminReviewStatus.NEEDS_REVIEW, 0)), any(), any())).willReturn(ReviewQueuePage.VIEW);

        mockMvc.perform(get("/admin/reviews")).andExpect(view().name(ReviewQueuePage.VIEW));
    }

    @Test
    void 셋리스트와_아티스트는_아티스트_권한_화면으로_보낸다() throws Exception {
        mockMvc.perform(get("/admin/reviews").param("target", "SETLIST"))
                .andExpect(redirectedUrl("/admin/artists/reviews/setlists?status=NEEDS_REVIEW"));
        mockMvc.perform(get("/admin/reviews").param("target", "ARTIST"))
                .andExpect(redirectedUrl("/admin/artists?gap=NEEDS_REVIEW"));
    }

    @Test
    void 고른_항목의_상태를_바꾸고_보던_탭으로_돌아간다() throws Exception {
        mockMvc.perform(post("/admin/reviews/bulk").param("target", "LINEUP").param("status", "NEEDS_REVIEW")
                        .param("ids", "4", "5").param("action", "REVIEWED"))
                .andExpect(redirectedUrl("/admin/reviews?target=LINEUP&status=NEEDS_REVIEW"));

        then(reviewBulkUpdater).should().apply(eq(AdminReviewTarget.LINEUP), any(ReviewBulkForm.class), any());
    }

    @Test
    void 이_화면에서는_셋리스트_검수를_바꾸지_않는다() throws Exception {
        mockMvc.perform(post("/admin/reviews/bulk").param("target", "SETLIST").param("ids", "1").param("action", "REVIEWED"))
                .andExpect(flash().attributeExists("errorMessage"));

        then(reviewBulkUpdater).should(never()).apply(any(), any(), any());
    }
}
