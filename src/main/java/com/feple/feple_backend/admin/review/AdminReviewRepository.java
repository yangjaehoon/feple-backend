package com.feple.feple_backend.admin.review;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdminReviewRepository extends JpaRepository<AdminReview, Long> {

    Optional<AdminReview> findByTargetTypeAndTargetId(AdminReviewTarget targetType, Long targetId);

    List<AdminReview> findByTargetTypeAndTargetIdIn(AdminReviewTarget targetType, Collection<Long> targetIds);

    List<AdminReview> findByTargetTypeAndStatusOrderByUpdatedAtDesc(AdminReviewTarget targetType,
                                                                    AdminReviewStatus status);

    // ── 검수 모아 보기의 탭 숫자. 화면에 보이는 항목과 맞도록 삭제된(휴지통) 대상은 세지 않는다 ──

    @Query("SELECT COUNT(r) FROM AdminReview r JOIN Festival f ON f.id = r.targetId "
            + "WHERE r.targetType = :type AND r.status = :status AND f.deletedAt IS NULL")
    long countOnLiveFestivals(@Param("type") AdminReviewTarget type, @Param("status") AdminReviewStatus status);

    @Query("SELECT COUNT(r) FROM AdminReview r JOIN ArtistFestival af ON af.id = r.targetId "
            + "JOIN af.artist a JOIN af.festival f "
            + "WHERE r.targetType = :type AND r.status = :status AND a.deletedAt IS NULL AND f.deletedAt IS NULL")
    long countOnLiveAppearances(@Param("type") AdminReviewTarget type, @Param("status") AdminReviewStatus status);

    @Query("SELECT COUNT(r) FROM AdminReview r JOIN Artist a ON a.id = r.targetId "
            + "WHERE r.targetType = :type AND r.status = :status AND a.deletedAt IS NULL")
    long countOnLiveArtists(@Param("type") AdminReviewTarget type, @Param("status") AdminReviewStatus status);

    // ── 일괄 변경할 id 중 실제로 있는(삭제되지 않은) 대상만 고른다 ──

    @Query("SELECT f.id FROM Festival f WHERE f.id IN :ids AND f.deletedAt IS NULL")
    Set<Long> findLiveFestivalIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT af.id FROM ArtistFestival af WHERE af.id IN :ids "
            + "AND af.artist.deletedAt IS NULL AND af.festival.deletedAt IS NULL")
    Set<Long> findLiveAppearanceIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT a.id FROM Artist a WHERE a.id IN :ids AND a.deletedAt IS NULL")
    Set<Long> findLiveArtistIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT r.targetId FROM AdminReview r WHERE r.targetType = :targetType AND r.status = :status")
    Set<Long> findTargetIds(@Param("targetType") AdminReviewTarget targetType,
                            @Param("status") AdminReviewStatus status);
}
