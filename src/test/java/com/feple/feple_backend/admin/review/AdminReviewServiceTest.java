package com.feple.feple_backend.admin.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminReviewServiceTest {

    @Mock AdminReviewRepository adminReviewRepository;
    @Captor ArgumentCaptor<AdminReview> saved;

    @InjectMocks AdminReviewService service;

    private AdminReview givenSavedReview(AdminReviewDto content) {
        AdminReview review = new AdminReview(AdminReviewTarget.ARTIST, 1L);
        ReflectionTestUtils.setField(review, "id", 10L);
        review.update(content);
        given(adminReviewRepository.findByTargetTypeAndTargetId(AdminReviewTarget.ARTIST, 1L))
                .willReturn(Optional.of(review));
        return review;
    }

    @Test
    void 처음_저장하면_새로_만든다() {
        given(adminReviewRepository.findByTargetTypeAndTargetId(AdminReviewTarget.ARTIST, 1L))
                .willReturn(Optional.empty());

        service.saveReview(AdminReviewTarget.ARTIST, 1L,
                new AdminReviewDto(AdminReviewStatus.REVIEWED, " https://src.example ", " "));

        then(adminReviewRepository).should().save(saved.capture());
        assertThat(AdminReviewDto.from(saved.getValue()))
                .isEqualTo(new AdminReviewDto(AdminReviewStatus.REVIEWED, "https://src.example", null));
        assertThat(saved.getValue().getUpdatedAt()).isNotNull();
    }

    @Test
    void 모두_비워_저장하면_지운다() {
        AdminReview review = givenSavedReview(new AdminReviewDto(AdminReviewStatus.REVIEWED, null, null));

        service.saveReview(AdminReviewTarget.ARTIST, 1L, new AdminReviewDto(null, "", " "));

        then(adminReviewRepository).should().delete(review);
        then(adminReviewRepository).should(never()).save(any());
    }

    @Test
    void 웹_주소가_아닌_출처는_거부한다() {
        AdminReviewDto input = new AdminReviewDto(null, "javascript:alert(1)", null);

        assertThatThrownBy(() -> service.saveReview(AdminReviewTarget.ARTIST, 1L, input))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("http://");
        then(adminReviewRepository).shouldHaveNoInteractions();
    }

    @Test
    void 일괄_입력_표시는_메모와_기존_출처를_유지한다() {
        AdminReview review = givenSavedReview(
                new AdminReviewDto(null, "https://old.example", "메모"));

        service.markNeedsReview(AdminReviewTarget.ARTIST, 1L, " ");
        assertThat(AdminReviewDto.from(review))
                .isEqualTo(new AdminReviewDto(AdminReviewStatus.NEEDS_REVIEW, "https://old.example", "메모"));

        service.markNeedsReview(AdminReviewTarget.ARTIST, 1L, "https://new.example");
        assertThat(review.getSourceUrl()).isEqualTo("https://new.example");
    }

    @Test
    void 일괄_입력_표시는_검수_완료를_덮어쓰지_않는다() {
        AdminReview review = givenSavedReview(new AdminReviewDto(AdminReviewStatus.REVIEWED, null, "메모"));

        service.markNeedsReview(AdminReviewTarget.ARTIST, 1L, "https://new.example");

        assertThat(AdminReviewDto.from(review))
                .isEqualTo(new AdminReviewDto(AdminReviewStatus.REVIEWED, "https://new.example", "메모"));
    }

    @Test
    void 웹_주소인_출처만_링크로_연다() {
        assertThat(new AdminReviewDto(null, "HTTPS://src.example", null).sourceLink()).isEqualTo("HTTPS://src.example");
        assertThat(new AdminReviewDto(null, "javascript:alert(1)", null).sourceLink()).isNull();
        assertThat(AdminReviewDto.EMPTY.sourceLink()).isNull();
    }
}
