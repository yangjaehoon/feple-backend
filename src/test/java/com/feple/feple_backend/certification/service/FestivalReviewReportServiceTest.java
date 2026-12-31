package com.feple.feple_backend.certification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.certification.entity.FestivalCertification;
import com.feple.feple_backend.certification.entity.FestivalReviewReport;
import com.feple.feple_backend.certification.repository.FestivalCertificationRepository;
import com.feple.feple_backend.certification.repository.FestivalReviewReportRepository;
import com.feple.feple_backend.global.ReportTypes;
import com.feple.feple_backend.global.dto.ReportSubmitRequest;
import com.feple.feple_backend.global.entity.ReportReason;
import com.feple.feple_backend.global.entity.ReportStatus;
import com.feple.feple_backend.global.exception.ConflictException;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.global.exception.ResourceNotFoundException;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalReviewReportServiceTest {

    private static final Long CERT_ID = 10L;
    private static final Long AUTHOR_ID = 1L;
    private static final Long REPORTER_ID = 2L;
    private static final ReportSubmitRequest COMMAND = new ReportSubmitRequest(ReportReason.ABUSE, "욕설");

    @Mock FestivalReviewReportRepository reportRepository;
    @Mock FestivalCertificationRepository certificationRepository;
    @Mock UserRepository userRepository;
    @Mock FestivalReviewRemover reviewRemover;
    @InjectMocks FestivalReviewReportService service;

    private FestivalCertification reviewedCert() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.hasReviewText()).willReturn(true);
        given(cert.getUserId()).willReturn(AUTHOR_ID);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));
        return cert;
    }

    @Test
    void 공개된_후기를_신고하면_대기_신고가_저장된다() {
        FestivalCertification cert = reviewedCert();
        User reporter = mock(User.class);
        given(userRepository.findById(REPORTER_ID)).willReturn(Optional.of(reporter));

        service.submitReport(CERT_ID, REPORTER_ID, COMMAND);

        ArgumentCaptor<FestivalReviewReport> captor = ArgumentCaptor.forClass(FestivalReviewReport.class);
        then(reportRepository).should().save(captor.capture());
        assertThat(captor.getValue().getCertification()).isSameAs(cert);
        assertThat(captor.getValue().getReason()).isEqualTo(ReportReason.ABUSE);
        assertThat(captor.getValue().getStatus()).isEqualTo(ReportStatus.PENDING);
    }

    // 별점만 있거나 관리자가 이미 내린 후기는 목록에 글이 없어 신고할 내용이 없다
    @Test
    void 글이_없는_후기는_신고할_수_없다() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(cert.hasReviewText()).willReturn(false);
        given(certificationRepository.findById(CERT_ID)).willReturn(Optional.of(cert));

        assertThatThrownBy(() -> service.submitReport(CERT_ID, REPORTER_ID, COMMAND))
                .isInstanceOf(ResourceNotFoundException.class);
        then(reportRepository).should(never()).save(any());
    }

    @Test
    void 자기_후기는_신고할_수_없다() {
        reviewedCert();

        assertThatThrownBy(() -> service.submitReport(CERT_ID, AUTHOR_ID, COMMAND))
                .isInstanceOf(InvalidRequestException.class);
        then(reportRepository).should(never()).save(any());
    }

    @Test
    void 같은_후기를_두_번_신고하면_409() {
        reviewedCert();
        given(reportRepository.existsByReporterIdAndCertificationId(REPORTER_ID, CERT_ID)).willReturn(true);

        assertThatThrownBy(() -> service.submitReport(CERT_ID, REPORTER_ID, COMMAND))
                .isInstanceOf(ConflictException.class);
        then(reportRepository).should(never()).save(any());
    }

    // 신고 목록의 "삭제"는 후기 글만 내린다 — 인증 상세 화면의 "후기 내리기"와 같은 경로
    @Test
    void 신고_삭제는_후기_내리기로_위임한다() {
        FestivalReviewReport report = mock(FestivalReviewReport.class);
        given(report.getCertificationId()).willReturn(CERT_ID);
        given(reportRepository.findById(5L)).willReturn(Optional.of(report));

        service.deleteContentAndResolve(5L);

        then(reviewRemover).should().removeReview(CERT_ID);
    }

    @Test
    void 신고_유형은_review() {
        assertThat(service.getReportType()).isEqualTo(ReportTypes.REVIEW);
    }

    @Test
    void 작성자별_신고_수는_빈_목록이면_조회하지_않는다() {
        assertThat(service.getAuthorReportCounts(List.of())).isEmpty();
        then(reportRepository).should(never()).countByAuthorIds(any());
    }
}
