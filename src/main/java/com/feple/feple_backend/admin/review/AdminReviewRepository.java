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

    @Query("SELECT r.targetId FROM AdminReview r WHERE r.targetType = :targetType AND r.status = :status")
    Set<Long> findTargetIds(@Param("targetType") AdminReviewTarget targetType,
                            @Param("status") AdminReviewStatus status);
}
