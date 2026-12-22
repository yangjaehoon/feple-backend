package com.feple.feple_backend.admin.artist;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.review.ReviewBulkForm;
import com.feple.feple_backend.admin.review.ReviewBulkUpdater;
import com.feple.feple_backend.admin.review.ReviewQueuePage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class ArtistReviewAdminControllerTest {

    @Mock ReviewBulkUpdater reviewBulkUpdater;
    @Mock ReviewQueuePage reviewQueuePage;

    @InjectMocks ArtistReviewAdminController controller;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void 고른_아티스트의_검수_상태를_바꾸고_보던_목록으로_돌아간다() throws Exception {
        mockMvc.perform(post("/admin/artists/reviews/bulk").param("ids", "1", "2", "3").param("action", "NEEDS_REVIEW")
                        .param("page", "2").param("gap", "NO_SETLIST"))
                .andExpect(redirectedUrl("/admin/artists?page=2&gap=NO_SETLIST"));

        then(reviewBulkUpdater).should().apply(eq(AdminReviewTarget.ARTIST), any(ReviewBulkForm.class), any());
    }

    @Test
    void 셋리스트_검수는_아티스트_권한_화면에서_바꾼다() throws Exception {
        mockMvc.perform(post("/admin/artists/reviews/setlists/bulk").param("status", "NEEDS_REVIEW")
                        .param("ids", "4").param("action", "REVIEWED"))
                .andExpect(redirectedUrl("/admin/artists/reviews/setlists?status=NEEDS_REVIEW"));

        then(reviewBulkUpdater).should().apply(eq(AdminReviewTarget.SETLIST), any(ReviewBulkForm.class), any());
    }
}
