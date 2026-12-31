package com.feple.feple_backend.certification.service;

import com.feple.feple_backend.admin.service.ReportAdminService;
import com.feple.feple_backend.certification.entity.FestivalCertification;
import com.feple.feple_backend.certification.entity.FestivalReviewReport;
import com.feple.feple_backend.certification.repository.FestivalCertificationRepository;
import com.feple.feple_backend.certification.repository.FestivalReviewReportRepository;
import com.feple.feple_backend.global.DuplicateInsertGuard;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.QueryResultMapper;
import com.feple.feple_backend.global.ReportRejectionService;
import com.feple.feple_backend.global.ReportTypes;
import com.feple.feple_backend.global.cache.EvictAdminReportCaches;
import com.feple.feple_backend.global.dto.ReportSubmitRequest;
import com.feple.feple_backend.global.entity.ReportStatus;
import com.feple.feple_backend.global.exception.ConflictException;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.global.exception.ResourceNotFoundException;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.repository.UserRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 페스티벌 한줄 후기 신고. 후기에는 작성자 프로필로 가는 길이 없어 앱에서 차단할 수 없으므로,
 * 신고 → 관리자 "삭제"(후기 글 내리기)가 유일한 조치 경로다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FestivalReviewReportService implements ReportAdminService<FestivalReviewReport> {

    private static final String ALREADY_REPORTED_MESSAGE = "이미 신고한 후기입니다.";

    private final FestivalReviewReportRepository reportRepository;
    private final FestivalCertificationRepository certificationRepository;
    private final UserRepository userRepository;
    private final FestivalReviewRemover reviewRemover;

    // 다른 신고 유형(PostReportService 등)의 submitReport와 구조가 같지만, 빌더 타입이 전부 달라
    // 제네릭으로 묶으면 콜백만 많아져 통합하지 않는다(ArtistPhotoReportService 주석과 같은 이유).
    @Transactional
    @EvictAdminReportCaches
    public void submitReport(Long certificationId, Long reporterId, ReportSubmitRequest command) {
        FestivalCertification cert =
                EntityLoader.getOrThrow(certificationRepository::findById, certificationId, "후기");
        // 공개 목록에 글이 보이는 후기만 신고 대상이다 — 별점만 있거나 이미 내려간 후기는 신고할 내용이 없다
        if (!cert.hasReviewText()) {
            throw ResourceNotFoundException.of("후기", certificationId);
        }
        if (cert.getUserId().equals(reporterId)) {
            throw new InvalidRequestException("자신의 후기는 신고할 수 없습니다.");
        }
        if (reportRepository.existsByReporterIdAndCertificationId(reporterId, certificationId)) {
            throw new ConflictException(ALREADY_REPORTED_MESSAGE);
        }
        User reporter = EntityLoader.getOrThrow(userRepository::findById, reporterId, "사용자");
        // existsBy 확인과 save 사이의 동시 중복 신고는 유니크 제약(reporter_id, certification_id)이 막는다
        DuplicateInsertGuard.save(() -> reportRepository.save(FestivalReviewReport.builder()
                .certification(cert)
                .reporter(reporter)
                .reason(command.reason())
                .detail(command.detail())
                .build()), ALREADY_REPORTED_MESSAGE);
    }

    @Override
    @Cacheable(value = "adminReportTypeCounts", key = "'reviewPending'")
    public long getPendingCount() {
        return reportRepository.countByStatus(ReportStatus.PENDING);
    }

    @Override
    @Cacheable(value = "adminReportTypeCounts", key = "'reviewTotal'")
    public long getTotalCount() {
        return reportRepository.count();
    }

    @Override
    public String getReportType() { return ReportTypes.REVIEW; }

    @Override
    public Page<FestivalReviewReport> findPendingReports(PageRequest pageable) {
        return reportRepository.findByStatusOrderByCreatedAtDesc(ReportStatus.PENDING, pageable);
    }

    @Override
    public Page<FestivalReviewReport> findAllReports(PageRequest pageable) {
        return reportRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @Override
    public Page<FestivalReviewReport> searchReportsByKeyword(String keyword, ReportStatus status, PageRequest pageable) {
        return reportRepository.searchByKeyword(keyword, status, pageable);
    }

    // "삭제" = 후기 글만 내린다. 인증·별점과 신고 기록은 남기고, 같은 후기의 대기 신고를 함께 처리 완료로 바꾼다.
    @Override
    @EvictAdminReportCaches
    @Transactional
    public void deleteContentAndResolve(Long reportId) {
        FestivalReviewReport report = EntityLoader.getOrThrow(reportRepository::findById, reportId, "신고");
        reviewRemover.removeReview(report.getCertificationId());
    }

    @Override
    @EvictAdminReportCaches
    @Transactional
    public void dismissReport(Long reportId) {
        ReportRejectionService.reject(reportRepository, reportId);
    }

    @Override
    @EvictAdminReportCaches
    @Transactional
    public void bulkDismiss(List<Long> ids) {
        ReportRejectionService.bulkDismiss(reportRepository, ids);
    }

    @Override
    public Long extractAuthorId(FestivalReviewReport report) { return report.getAuthorId(); }

    @Override
    public Map<Long, Long> getAuthorReportCounts(Collection<Long> userIds) {
        if (userIds.isEmpty()) return Map.of();
        return QueryResultMapper.toLongMap(reportRepository.countByAuthorIds(userIds));
    }

    /** 회원 완전 삭제(hardDelete) 시 이 유저가 낸 후기 신고를 비운다 (reporter_id FK RESTRICT). */
    @Transactional
    public void removeReportsByReporter(Long reporterId) {
        reportRepository.deleteByReporterId(reporterId);
    }
}
