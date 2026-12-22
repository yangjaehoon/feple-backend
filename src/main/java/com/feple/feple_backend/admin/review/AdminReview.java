package com.feple.feple_backend.admin.review;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 관리자가 입력한 정보의 출처와 검수 상태. 대상마다 최대 한 행이며, 사용자 API에는 노출하지 않는다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "admin_review", uniqueConstraints =
        @UniqueConstraint(name = "uq_admin_review_target", columnNames = {"target_type", "target_id"}))
public class AdminReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AdminReviewTarget targetType;

    @Column(nullable = false)
    private Long targetId;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AdminReviewStatus status;

    @Column(length = 1000)
    private String sourceUrl;

    @Column(length = 1000)
    private String memo;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    AdminReview(AdminReviewTarget targetType, Long targetId) {
        this.targetType = targetType;
        this.targetId = targetId;
    }

    /** 상태만 바꾸고 출처·메모는 그대로 둔다. status가 null이면 검수 표시를 지운다. */
    void changeStatus(AdminReviewStatus status) {
        this.status = status;
        this.updatedAt = LocalDateTime.now();
    }

    /** 상태·출처·메모가 모두 비었는지 — 비면 행을 지운다 */
    boolean isBlank() {
        return status == null && sourceUrl == null && memo == null;
    }

    void update(AdminReviewDto review) {
        this.status = review.reviewStatus();
        this.sourceUrl = review.sourceUrl();
        this.memo = review.reviewMemo();
        this.updatedAt = LocalDateTime.now();
    }
}
