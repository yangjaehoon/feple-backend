package com.feple.feple_backend.admin.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.LongStream;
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

    // ── changeStatus ─────────────────────────────────────────────────────

    @Test
    void 여러_대상의_상태를_한_번에_바꾸고_출처와_메모는_그대로_둔다() {
        AdminReview existing = new AdminReview(AdminReviewTarget.ARTIST, 1L);
        ReflectionTestUtils.setField(existing, "id", 10L);
        existing.update(new AdminReviewDto(AdminReviewStatus.REVIEWED, "https://src.example", "메모"));
        given(adminReviewRepository.findLiveArtistIds(Set.of(1L, 2L))).willReturn(Set.of(1L, 2L));
        given(adminReviewRepository.findByTargetTypeAndTargetIdIn(AdminReviewTarget.ARTIST, Set.of(1L, 2L)))
                .willReturn(List.of(existing));

        int changed = service.changeStatus(AdminReviewTarget.ARTIST, List.of(1L, 2L, 2L), AdminReviewStatus.NEEDS_REVIEW);

        assertThat(changed).isEqualTo(2);
        then(adminReviewRepository).should(times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(AdminReviewDto::from).containsExactly(
                new AdminReviewDto(AdminReviewStatus.NEEDS_REVIEW, "https://src.example", "메모"),
                new AdminReviewDto(AdminReviewStatus.NEEDS_REVIEW, null, null));
    }

    @Test
    void 검수_표시를_지우면_출처와_메모가_없는_행은_삭제하고_없던_대상은_건너뛴다() {
        AdminReview statusOnly = new AdminReview(AdminReviewTarget.ARTIST, 1L);
        ReflectionTestUtils.setField(statusOnly, "id", 10L);
        statusOnly.update(new AdminReviewDto(AdminReviewStatus.NEEDS_REVIEW, null, null));
        given(adminReviewRepository.findLiveArtistIds(Set.of(1L, 2L))).willReturn(Set.of(1L, 2L));
        given(adminReviewRepository.findByTargetTypeAndTargetIdIn(AdminReviewTarget.ARTIST, Set.of(1L, 2L)))
                .willReturn(List.of(statusOnly));

        int changed = service.changeStatus(AdminReviewTarget.ARTIST, List.of(1L, 2L), null);

        assertThat(changed).isEqualTo(1);
        then(adminReviewRepository).should().delete(statusOnly);
        then(adminReviewRepository).should(never()).save(any());
    }

    @Test
    void 이미_같은_상태면_바꾸지_않는다() {
        AdminReview reviewed = new AdminReview(AdminReviewTarget.ARTIST, 1L);
        ReflectionTestUtils.setField(reviewed, "id", 10L);
        reviewed.update(new AdminReviewDto(AdminReviewStatus.REVIEWED, null, null));
        given(adminReviewRepository.findLiveArtistIds(Set.of(1L))).willReturn(Set.of(1L));
        given(adminReviewRepository.findByTargetTypeAndTargetIdIn(AdminReviewTarget.ARTIST, Set.of(1L)))
                .willReturn(List.of(reviewed));

        assertThat(service.changeStatus(AdminReviewTarget.ARTIST, List.of(1L), AdminReviewStatus.REVIEWED)).isZero();
        then(adminReviewRepository).should(never()).save(any());
    }

    @Test
    void 없거나_삭제된_대상과_빈_id는_건너뛰고_검수_행을_만들지_않는다() {
        List<Long> ids = new ArrayList<>(List.of(7L, 999L));
        ids.add(null);
        given(adminReviewRepository.findLiveFestivalIds(Set.of(7L, 999L))).willReturn(Set.of(7L));
        given(adminReviewRepository.findByTargetTypeAndTargetIdIn(AdminReviewTarget.LINEUP, Set.of(7L)))
                .willReturn(List.of());

        int changed = service.changeStatus(AdminReviewTarget.LINEUP, ids, AdminReviewStatus.NEEDS_REVIEW);

        assertThat(changed).isEqualTo(1);
        then(adminReviewRepository).should().save(saved.capture());
        assertThat(saved.getValue().getTargetId()).isEqualTo(7L);
    }

    @Test
    void 선택이_없거나_너무_많으면_거부한다() {
        assertThatThrownBy(() -> service.changeStatus(AdminReviewTarget.ARTIST, List.of(), AdminReviewStatus.REVIEWED))
                .isInstanceOf(InvalidRequestException.class);
        List<Long> tooMany = LongStream.rangeClosed(1, AdminReviewService.BULK_MAX + 1).boxed().toList();
        assertThatThrownBy(() -> service.changeStatus(AdminReviewTarget.ARTIST, tooMany, AdminReviewStatus.REVIEWED))
                .isInstanceOf(InvalidRequestException.class);
    }
}
