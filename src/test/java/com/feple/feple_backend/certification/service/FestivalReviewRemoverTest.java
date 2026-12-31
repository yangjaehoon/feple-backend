package com.feple.feple_backend.certification.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.certification.entity.FestivalCertification;
import com.feple.feple_backend.certification.entity.FestivalReviewReport;
import com.feple.feple_backend.certification.repository.FestivalCertificationRepository;
import com.feple.feple_backend.certification.repository.FestivalReviewReportRepository;
import com.feple.feple_backend.global.entity.ReportStatus;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalReviewRemoverTest {

    @Mock FestivalCertificationRepository certificationRepository;
    @Mock FestivalReviewReportRepository reportRepository;
    @InjectMocks FestivalReviewRemover remover;

    @Test
    void 후기_글을_지우고_대기_신고만_처리_완료로_바꾼다() {
        FestivalCertification cert = mock(FestivalCertification.class);
        given(certificationRepository.findById(10L)).willReturn(Optional.of(cert));
        FestivalReviewReport pending = mock(FestivalReviewReport.class);
        given(pending.isPending()).willReturn(true);
        FestivalReviewReport dismissed = mock(FestivalReviewReport.class);
        given(dismissed.isPending()).willReturn(false);
        given(reportRepository.findByCertificationId(10L)).willReturn(List.of(pending, dismissed));

        remover.removeReview(10L);

        then(cert).should().clearReview();
        then(pending).should().resolve(ReportStatus.POST_DELETED);
        then(dismissed).should(never()).resolve(ReportStatus.POST_DELETED);
    }
}
