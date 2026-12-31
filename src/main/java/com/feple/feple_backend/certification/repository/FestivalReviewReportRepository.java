package com.feple.feple_backend.certification.repository;

import com.feple.feple_backend.certification.entity.FestivalReviewReport;
import com.feple.feple_backend.global.entity.ReportStatus;
import com.feple.feple_backend.global.repository.BaseReportRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalReviewReportRepository extends BaseReportRepository<FestivalReviewReport> {

    @Query("SELECT CASE WHEN COUNT(r) > 0 THEN TRUE ELSE FALSE END FROM FestivalReviewReport r "
            + "WHERE r.reporter.id = :reporterId AND r.certification.id = :certificationId")
    boolean existsByReporterIdAndCertificationId(@Param("reporterId") Long reporterId,
                                                 @Param("certificationId") Long certificationId);

    @Override
    @EntityGraph(attributePaths = {"certification", "certification.user", "certification.festival", "reporter"})
    Page<FestivalReviewReport> findByStatusOrderByCreatedAtDesc(ReportStatus status, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"certification", "certification.user", "certification.festival", "reporter"})
    Page<FestivalReviewReport> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"certification", "certification.user", "certification.festival", "reporter"})
    @Query("SELECT r FROM FestivalReviewReport r WHERE "
            + "(:status IS NULL OR r.status = :status) AND "
            + "(LOWER(r.certification.userReview) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' OR "
            + " LOWER(r.certification.festival.title) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' OR "
            + " LOWER(r.certification.user.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!' OR "
            + " LOWER(r.reporter.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')) ESCAPE '!') "
            + "ORDER BY r.createdAt DESC")
    Page<FestivalReviewReport> searchByKeyword(@Param("keyword") String keyword,
                                               @Param("status") ReportStatus status,
                                               Pageable pageable);

    @Query("SELECT r FROM FestivalReviewReport r WHERE r.certification.id = :certificationId")
    List<FestivalReviewReport> findByCertificationId(@Param("certificationId") Long certificationId);

    @Query("SELECT r.certification.user.id, COUNT(r) FROM FestivalReviewReport r "
            + "WHERE r.certification.user.id IN :userIds GROUP BY r.certification.user.id")
    List<Object[]> countByAuthorIds(@Param("userIds") Collection<Long> userIds);

    // 인증 행을 지우기 전에 비운다 (certification_id FK RESTRICT) — 탈퇴·거절 후 재신청 경로
    @Modifying
    @Query("DELETE FROM FestivalReviewReport r WHERE r.certification.id IN :certificationIds")
    void deleteByCertificationIdIn(@Param("certificationIds") Collection<Long> certificationIds);

    // 회원 완전 삭제(hardDelete) 시 users 행 물리 삭제 전에 이 유저가 낸 신고를 비운다 (reporter_id FK RESTRICT)
    @Modifying
    @Query("DELETE FROM FestivalReviewReport r WHERE r.reporter.id = :reporterId")
    void deleteByReporterId(@Param("reporterId") Long reporterId);
}
