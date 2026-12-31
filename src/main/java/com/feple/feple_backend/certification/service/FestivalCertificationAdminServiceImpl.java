package com.feple.feple_backend.certification.service;

import com.feple.feple_backend.certification.entity.CertificationStatus;
import com.feple.feple_backend.certification.entity.FestivalCertification;
import com.feple.feple_backend.certification.event.CertificationApprovedEvent;
import com.feple.feple_backend.certification.event.CertificationRejectedEvent;
import com.feple.feple_backend.certification.repository.FestivalCertificationRepository;
import com.feple.feple_backend.file.service.S3PresignService;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.JpqlLikeEscaper;
import com.feple.feple_backend.global.PageSize;
import com.feple.feple_backend.global.PageableFactory;
import com.feple.feple_backend.global.cache.EvictAdminPendingCaches;
import com.feple.feple_backend.global.cache.EvictAdminReportCaches;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.user.service.PointService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalCertificationAdminServiceImpl implements FestivalCertificationAdminService {

    private final FestivalCertificationRepository certificationRepository;
    private final S3PresignService s3PresignService;
    private final ApplicationEventPublisher eventPublisher;
    private final PointService pointService;
    private final FestivalReviewRemover reviewRemover;

    @Override
    @Transactional(readOnly = true)
    public Set<Long> getApprovedUserIds(Long festivalId) {
        return certificationRepository.findApprovedUserIdsByFestivalId(festivalId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<FestivalCertification> getByStatus(CertificationStatus status, int page) {
        Pageable pageable = PageableFactory.orderByLatestFirst(page, PageSize.DEFAULT_PAGE_SIZE);
        if (status == null) {
            return certificationRepository.findAllWithUserAndFestival(pageable);
        }
        return certificationRepository.findByStatus(status, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<FestivalCertification> searchByKeyword(String keyword, CertificationStatus status, int page) {
        Pageable pageable = PageableFactory.orderByLatestFirst(page, PageSize.DEFAULT_PAGE_SIZE);
        // keyword는 컨트롤러에서 항상 채워 넘기지만, null이면 NPE가 그대로 500으로 나간다
        String escaped = keyword == null ? "" : JpqlLikeEscaper.escape(keyword.trim());
        return certificationRepository.searchByKeyword(escaped, status, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public FestivalCertification getById(Long id) {
        return EntityLoader.getOrThrow(certificationRepository::findWithUserAndFestivalById, id, "인증 신청");
    }

    @Override
    @EvictAdminPendingCaches
    @Transactional
    public void approve(Long certId, String reviewerName) {
        FestivalCertification cert = getById(certId);
        requirePending(cert);
        approveOne(cert, reviewerName);
    }

    @Override
    @EvictAdminPendingCaches
    @Transactional
    public void reject(Long certId, String rejectionMessage, String reviewerName) {
        FestivalCertification cert = getById(certId);
        requirePending(cert);
        rejectOne(cert, rejectionMessage, reviewerName);
    }

    // 이중 클릭·요청 재시도로 동일 인증이 두 번 승인/반려되며 포인트가 중복 지급되는 것을 방지
    // (bulkApprove/bulkReject는 filter(isPending)로 이미 동일하게 보호됨)
    private void requirePending(FestivalCertification cert) {
        if (!cert.isPending()) {
            throw new InvalidRequestException("이미 처리된 인증 신청입니다.");
        }
    }

    @Override
    @EvictAdminPendingCaches
    @Transactional
    public void bulkApprove(List<Long> ids, String reviewerName) {
        List<FestivalCertification> certs = certificationRepository.findWithUserAndFestivalByIdIn(ids).stream()
                .filter(FestivalCertification::isPending)
                .toList();
        certs.forEach(cert -> cert.approve(reviewerName));
        pointService.addCertApprovedPointsBulk(
                certs.stream().map(c -> new PointService.PointAward(c.getUserId(), c.getId())).toList());
        certs.forEach(cert -> eventPublisher.publishEvent(new CertificationApprovedEvent(
                cert.getUserId(), cert.getFestivalTitle(), cert.getFestivalTitleEn(), cert.getFestivalId())));
    }

    @Override
    @EvictAdminPendingCaches
    @Transactional
    public void bulkReject(List<Long> ids, String rejectionMessage, String reviewerName) {
        certificationRepository.findWithUserAndFestivalByIdIn(ids).stream()
                .filter(FestivalCertification::isPending)
                .forEach(cert -> rejectOne(cert, rejectionMessage, reviewerName));
    }

    // 트랜잭션 커밋 후에만 알림 발송 (커밋 실패 시 승인되지 않은 알림이 나가는 것을 방지)
    private void approveOne(FestivalCertification cert, String reviewerName) {
        cert.approve(reviewerName);
        pointService.addCertApprovedPoint(cert.getUserId(), cert.getId());
        eventPublisher.publishEvent(new CertificationApprovedEvent(
                cert.getUserId(),
                cert.getFestivalTitle(),
                cert.getFestivalTitleEn(),
                cert.getFestivalId()));
    }

    // 트랜잭션 커밋 후에만 알림 발송 (커밋 실패 시 거절되지 않은 알림이 나가는 것을 방지)
    private void rejectOne(FestivalCertification cert, String rejectionMessage, String reviewerName) {
        cert.reject(rejectionMessage, reviewerName);
        eventPublisher.publishEvent(new CertificationRejectedEvent(
                cert.getUserId(),
                cert.getFestivalTitle(),
                cert.getFestivalTitleEn(),
                cert.getFestivalId(),
                rejectionMessage));
    }

    @Override
    @Transactional(readOnly = true)
    public List<FestivalCertification> getByUserId(Long userId) {
        return certificationRepository.findByUserId(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FestivalCertification> getPendingPreview(int limit) {
        return certificationRepository
                .findByStatusOrderByCreatedAtDesc(CertificationStatus.PENDING, PageRequest.of(0, limit))
                .getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public long getPendingCount() {
        return certificationRepository.countByStatus(CertificationStatus.PENDING);
    }

    @Override
    @Transactional(readOnly = true)
    public long getTotalCount() {
        return certificationRepository.count();
    }

    @Override
    public String buildPhotoUrl(String photoKey) {
        return s3PresignService.presignGetUrl(photoKey);
    }

    // 신고 목록의 "삭제"와 같은 동작이라 FestivalReviewRemover 한 곳에 위임한다
    @Override
    @EvictAdminReportCaches
    @Transactional
    public void removeReview(Long certId) {
        reviewRemover.removeReview(certId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findNextPendingId(Long currentId) {
        List<Long> ids = certificationRepository.findNextPendingIds(currentId, PageRequest.of(0, 1));
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.get(0));
    }
}
