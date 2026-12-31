package com.feple.feple_backend.certification.service;

import com.feple.feple_backend.certification.entity.FestivalCertification;
import com.feple.feple_backend.certification.entity.FestivalReviewReport;
import com.feple.feple_backend.certification.repository.FestivalCertificationRepository;
import com.feple.feple_backend.certification.repository.FestivalReviewReportRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.entity.ReportStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자가 한줄 후기를 내린다. 인증 상세 화면의 "후기 내리기"와 신고 목록의 "삭제"가 같은 일을 하므로
 * 한 곳에 둔다 — 후기 글을 지우고 그 후기에 쌓인 대기 신고를 처리 완료로 바꾼다.
 */
@Component
@RequiredArgsConstructor
public class FestivalReviewRemover {

    private final FestivalCertificationRepository certificationRepository;
    private final FestivalReviewReportRepository reportRepository;

    @Transactional
    public void removeReview(Long certificationId) {
        FestivalCertification cert =
                EntityLoader.getOrThrow(certificationRepository::findById, certificationId, "후기");
        cert.clearReview();
        reportRepository.findByCertificationId(certificationId).stream()
                .filter(FestivalReviewReport::isPending)
                .forEach(report -> report.resolve(ReportStatus.POST_DELETED));
    }
}
