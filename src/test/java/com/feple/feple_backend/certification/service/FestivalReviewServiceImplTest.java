package com.feple.feple_backend.certification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.badword.BadWordValidator;
import com.feple.feple_backend.certification.dto.CertificationRatingRequestDto;
import com.feple.feple_backend.certification.dto.FestivalReviewDto;
import com.feple.feple_backend.certification.entity.FestivalCertification;
import com.feple.feple_backend.certification.repository.CertificationReviewLikeRepository;
import com.feple.feple_backend.certification.repository.FestivalCertificationRepository;
import com.feple.feple_backend.global.exception.BadWordException;
import com.feple.feple_backend.userblock.service.BlockedContentFilter;
import com.feple.feple_backend.userblock.service.UserBlockService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class FestivalReviewServiceImplTest {

    @Mock FestivalCertificationRepository certificationRepository;
    @Mock CertificationReviewLikeRepository reviewLikeRepository;
    @Mock BadWordValidator badWordValidator;
    @Spy BlockedContentFilter blockedContentFilter = new BlockedContentFilter(mock(UserBlockService.class));

    @InjectMocks FestivalReviewServiceImpl reviewService;

    private static final Long USER_ID = 1L;
    private static final Long CERT_ID = 10L;
    private static final Long FESTIVAL_ID = 2L;

    // ── submitRating ─────────────────────────────────────────────────

    @Test
    void 본인_인증에_평점_등록_성공() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.getUserId()).willReturn(USER_ID);
        given(cert.isApproved()).willReturn(true);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));

        reviewService.submitRating(USER_ID, CERT_ID, new CertificationRatingRequestDto(5, "좋았어요"));

        then(cert).should().rate(5, "좋았어요");
    }

    // 한줄 후기는 공개 목록에 보이므로 금칙어가 있으면 저장하지 않는다
    @Test
    void 금칙어가_든_한줄_후기는_저장하지_않는다() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.getUserId()).willReturn(USER_ID);
        given(cert.isApproved()).willReturn(true);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));
        willThrow(new BadWordException("review")).given(badWordValidator).validateField("review", "욕설");

        assertThatThrownBy(() -> reviewService.submitRating(USER_ID, CERT_ID, new CertificationRatingRequestDto(1, "욕설")))
                .isInstanceOf(BadWordException.class);
        then(cert).should(never()).rate(any(Integer.class), any());
    }

    @Test
    void 타인_인증에_평점_등록시_예외() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.getUserId()).willReturn(2L);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));

        assertThatThrownBy(() -> reviewService.submitRating(USER_ID, CERT_ID, new CertificationRatingRequestDto(5, "리뷰")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("본인의 인증만");
    }

    @Test
    void 미승인_인증에_평점_등록시_예외() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.getUserId()).willReturn(USER_ID);
        given(cert.isApproved()).willReturn(false);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));

        assertThatThrownBy(() -> reviewService.submitRating(USER_ID, CERT_ID, new CertificationRatingRequestDto(5, "리뷰")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("승인된 인증에만");
    }

    // ── getAverageRating / getRatingCount ────────────────────────────

    @Test
    void 평균_평점_소수점_첫째자리_반올림() {
        given(certificationRepository.getAverageRatingByFestivalId(FESTIVAL_ID)).willReturn(4.26);

        assertThat(reviewService.getAverageRating(FESTIVAL_ID)).isEqualTo(4.3);
    }

    @Test
    void 평점_없으면_평균_0_반환() {
        given(certificationRepository.getAverageRatingByFestivalId(FESTIVAL_ID)).willReturn(null);

        assertThat(reviewService.getAverageRating(FESTIVAL_ID)).isZero();
    }

    @Test
    void 평점_수_조회() {
        given(certificationRepository.getRatingCountByFestivalId(FESTIVAL_ID)).willReturn(7);

        assertThat(reviewService.getRatingCount(FESTIVAL_ID)).isEqualTo(7);
    }

    // ── getRatingDistribution ────────────────────────────────────────

    @Test
    void 평점_분포_없으면_모두_0() {
        given(certificationRepository.getRatingDistributionByFestivalId(FESTIVAL_ID)).willReturn(List.of());

        Map<Integer, Long> result = reviewService.getRatingDistribution(FESTIVAL_ID);

        assertThat(result).hasSize(5);
        assertThat(result.values()).allMatch(v -> v == 0L);
    }

    @Test
    void 평점_분포_반환() {
        given(certificationRepository.getRatingDistributionByFestivalId(FESTIVAL_ID))
                .willReturn(List.of(new Object[]{5, 3L}, new Object[]{4, 2L}));

        Map<Integer, Long> result = reviewService.getRatingDistribution(FESTIVAL_ID);

        assertThat(result).containsEntry(5, 3L).containsEntry(4, 2L).containsEntry(1, 0L);
    }

    // ── getFestivalReviewsPage ───────────────────────────────────────

    @Test
    void 리뷰_페이지_조회() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.getId()).willReturn(CERT_ID);
        given(certificationRepository.getRatingDistributionByFestivalId(FESTIVAL_ID)).willReturn(List.of());
        given(certificationRepository.findReviewsByFestivalId(any(), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(cert)));

        Map<String, Object> result = reviewService.getFestivalReviewsPage(FESTIVAL_ID, 0, USER_ID);

        assertThat(result).containsKeys("averageRating", "ratingCount", "distribution", "reviews", "totalPages", "hasNext");
    }

    // 내 후기면 앱이 신고 버튼을 숨긴다
    @Test
    void 리뷰_목록은_내_후기인지_알려준다() {
        FestivalCertification mine = mock(FestivalCertification.class);
        given(mine.getId()).willReturn(1L);
        given(mine.getUserId()).willReturn(USER_ID);
        FestivalCertification others = mock(FestivalCertification.class);
        given(others.getId()).willReturn(2L);
        given(others.getUserId()).willReturn(99L);
        given(certificationRepository.getRatingDistributionByFestivalId(FESTIVAL_ID)).willReturn(List.of());
        given(certificationRepository.findReviewsByFestivalId(any(), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(mine, others)));

        Map<String, Object> result = reviewService.getFestivalReviewsPage(FESTIVAL_ID, 0, USER_ID);

        @SuppressWarnings("unchecked")
        List<FestivalReviewDto> reviews = (List<FestivalReviewDto>) result.get("reviews");
        assertThat(reviews).extracting(FestivalReviewDto::mine).containsExactly(true, false);
    }

    // ── toggleReviewLike ─────────────────────────────────────────────

    @Test
    void 리뷰_좋아요_토글_등록() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.isApproved()).willReturn(true);
        given(cert.getRating()).willReturn(5);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));
        given(reviewLikeRepository.deleteByUserIdAndCertificationId(USER_ID, CERT_ID)).willReturn(0);

        boolean result = reviewService.toggleReviewLike(USER_ID, CERT_ID);

        assertThat(result).isTrue();
        then(certificationRepository).should().incrementLikeCount(CERT_ID);
    }

    @Test
    void 리뷰_좋아요_토글_취소() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.isApproved()).willReturn(true);
        given(cert.getRating()).willReturn(5);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));
        given(reviewLikeRepository.deleteByUserIdAndCertificationId(USER_ID, CERT_ID)).willReturn(1);

        boolean result = reviewService.toggleReviewLike(USER_ID, CERT_ID);

        assertThat(result).isFalse();
        then(certificationRepository).should().decrementLikeCount(CERT_ID);
    }

    @Test
    void 리뷰가_아니면_좋아요_토글시_예외() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.isApproved()).willReturn(true);
        given(cert.getRating()).willReturn(null);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));

        assertThatThrownBy(() -> reviewService.toggleReviewLike(USER_ID, CERT_ID))
                .isInstanceOf(IllegalArgumentException.class);
        then(reviewLikeRepository).should(never()).deleteByUserIdAndCertificationId(any(), any());
    }

    // ── removeReviewLikesByUser ──────────────────────────────────────

    @Test
    void 사용자_리뷰_좋아요_일괄_삭제() {
        reviewService.removeReviewLikesByUser(USER_ID);

        then(reviewLikeRepository).should().deleteByUserId(USER_ID);
        then(reviewLikeRepository).should().deleteByCertificationUserId(USER_ID);
    }
}
