package com.feple.feple_backend.admin.festival;

import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewStatus;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class FestivalReviewAdminControllerTest {

    @Mock AdminReviewService adminReviewService;
    @Mock AdminLogService adminLogService;

    @InjectMocks FestivalReviewAdminController controller;

    @Test
    void 페스티벌_정보와_라인업의_검수_상태를_한_번에_저장한다() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        mockMvc.perform(post("/admin/festivals/7/review")
                        .param("info.reviewMemo", "연령 제한 미확인")
                        .param("lineup.reviewStatus", "REVIEWED"))
                .andExpect(redirectedUrl("/admin/festivals/7#review"));

        then(adminReviewService).should().saveReview(AdminReviewTarget.FESTIVAL, 7L,
                new AdminReviewDto(null, null, "연령 제한 미확인"));
        then(adminReviewService).should().saveReview(AdminReviewTarget.LINEUP, 7L,
                new AdminReviewDto(AdminReviewStatus.REVIEWED, null, null));
    }
}
