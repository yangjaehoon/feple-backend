package com.feple.feple_backend.certification.entity;

import com.feple.feple_backend.global.entity.BaseTimeEntity;
import com.feple.feple_backend.global.entity.ReportReason;
import com.feple.feple_backend.global.entity.ReportStatus;
import com.feple.feple_backend.global.entity.ResolvableReport;
import com.feple.feple_backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 페스티벌 한줄 후기 신고. 후기는 인증 행(FestivalCertification)에 들어 있어 인증을 가리킨다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(
    name = "festival_review_report",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = {"reporter_id", "certification_id"})
    }
)
public class FestivalReviewReport extends BaseTimeEntity implements ResolvableReport {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "certification_id", nullable = false)
    private FestivalCertification certification;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportReason reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ReportStatus status = ReportStatus.PENDING;

    @Column
    private String detail;

    @Override
    public void resolve(ReportStatus newStatus) {
        this.status = newStatus;
    }

    @Override
    public boolean isPending() {
        return this.status == ReportStatus.PENDING;
    }

    public Long getCertificationId() { return certification.getId(); }
    /** 관리자가 이미 후기를 내렸으면 null. */
    public String getReviewText() { return certification.getUserReview(); }
    public Integer getRating() { return certification.getRating(); }
    public Long getFestivalId() { return certification.getFestivalId(); }
    public String getFestivalTitle() { return certification.getFestivalTitle(); }
    public Long getAuthorId() { return certification.getUserId(); }
    public String getAuthorNickname() { return certification.getUserNickname(); }
    public Long getReporterId() { return reporter.getId(); }
    public String getReporterNickname() { return reporter.getNickname(); }
}
