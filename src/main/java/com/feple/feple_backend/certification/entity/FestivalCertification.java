package com.feple.feple_backend.certification.entity;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.entity.BaseTimeEntity;
import com.feple.feple_backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(
    uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "festival_id"})
    },
    indexes = {
        @Index(name = "idx_festival_cert_status", columnList = "status")
    }
)
public class FestivalCertification extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "festival_id", nullable = false)
    private Festival festival;

    @Column(nullable = false)
    private String photoKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CertificationStatus status;

    @Column(length = 500)
    private String rejectionMessage;

    private LocalDateTime reviewedAt;

    private String reviewedBy;

    @Min(1)
    @Max(5)
    @Column(columnDefinition = "TINYINT")
    private Integer rating;

    @Column(length = 100)
    private String userReview;

    private LocalDateTime ratedAt;

    @Column(nullable = false)
    private int likeCount = 0;

    // 승인/거절 처리 전 상태(PENDING) 확인과 실제 쓰기 사이의 TOCTOU를 막는다 —
    // 동시 승인 요청이 둘 다 PENDING을 읽고 통과하면 포인트가 중복 지급될 수 있다.
    @Version
    private Long version;

    public Long getFestivalId() { return festival.getId(); }
    public String getFestivalTitle() { return festival.getTitle(); }
    public String getFestivalTitleEn() { return festival.getTitleEn(); }
    public String getFestivalPosterKey() { return festival.getPosterKey(); }
    public Long getUserId() { return user.getId(); }
    public String getUserNickname() { return user.getNickname(); }
    public String getUserEmail() { return user.getEmail(); }
    public boolean isPending() { return status == CertificationStatus.PENDING; }
    public boolean isApproved() { return status == CertificationStatus.APPROVED; }

    public static FestivalCertification create(User user, Festival festival, String photoKey) {
        FestivalCertification cert = new FestivalCertification();
        cert.user = user;
        cert.festival = festival;
        cert.photoKey = photoKey;
        cert.status = CertificationStatus.PENDING;
        return cert;
    }

    public void approve(String reviewerName) {
        this.status = CertificationStatus.APPROVED;
        this.rejectionMessage = null;
        this.reviewedAt = LocalDateTime.now();
        this.reviewedBy = reviewerName;
    }

    public void reject(String message, String reviewerName) {
        this.status = CertificationStatus.REJECTED;
        this.rejectionMessage = message;
        this.reviewedAt = LocalDateTime.now();
        this.reviewedBy = reviewerName;
    }

    public void rate(int rating, String review) {
        this.rating = rating;
        this.userReview = review;
        this.ratedAt = LocalDateTime.now();
    }

    /** 공개 후기 목록에 글이 보이는 후기인지(승인된 인증 + 비어 있지 않은 한줄 후기). */
    public boolean hasReviewText() {
        return isApproved() && userReview != null && !userReview.isBlank();
    }

    /** 관리자가 후기 글을 내린다. 별점은 글과 달리 내용이 없어 그대로 둔다. */
    public void clearReview() {
        this.userReview = null;
    }

}
