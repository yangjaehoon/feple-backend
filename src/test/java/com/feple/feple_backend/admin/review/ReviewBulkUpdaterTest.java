package com.feple.feple_backend.admin.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

@ExtendWith(MockitoExtension.class)
class ReviewBulkUpdaterTest {

    @Mock AdminReviewService adminReviewService;
    @Mock AdminLogService adminLogService;
    @InjectMocks ReviewBulkUpdater updater;

    @Test
    void 고른_대상의_상태를_바꾸고_바꾼_수를_알린다() {
        ReviewBulkForm form = new ReviewBulkForm();
        form.setIds(List.of(1L, 2L, 3L));
        form.setAction(ReviewBulkAction.NEEDS_REVIEW);
        given(adminReviewService.changeStatus(AdminReviewTarget.ARTIST, List.of(1L, 2L, 3L), AdminReviewStatus.NEEDS_REVIEW))
                .willReturn(2);
        RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

        updater.apply(AdminReviewTarget.ARTIST, form, ra);

        assertThat(ra.getFlashAttributes().get("successMessage"))
                .isEqualTo("선택한 3건 중 2건을 '검수 필요로 표시' 처리했습니다.");
    }

    @Test
    void 바꿀_상태를_고르지_않으면_거부한다() {
        ReviewBulkForm form = new ReviewBulkForm();
        form.setIds(List.of(1L));

        assertThatThrownBy(() -> updater.apply(AdminReviewTarget.ARTIST, form, new RedirectAttributesModelMap()))
                .isInstanceOf(InvalidRequestException.class);
        then(adminReviewService).should(never()).changeStatus(any(), any(), any());
    }
}
