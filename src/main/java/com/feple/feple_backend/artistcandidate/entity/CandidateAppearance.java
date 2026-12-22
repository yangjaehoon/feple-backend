package com.feple.feple_backend.artistcandidate.entity;

import com.feple.feple_backend.festival.entity.Festival;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** 후보 아티스트가 한 페스티벌에 출연한 기록. 정식 아티스트로 등록하면 라인업·타임테이블로 옮긴다. */
@Entity
@Table(name = "candidate_appearance")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CandidateAppearance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", nullable = false)
    private ArtistCandidate candidate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "festival_id", nullable = false)
    private Festival festival;

    private LocalDate performanceDate;

    private String stageName;

    private LocalTime startTime;

    private LocalTime endTime;

    // 종료 시간을 입력하지 않아 기본 공연 시간으로 계산한 값이면 true
    @Column(nullable = false)
    private boolean endTimeEstimated;

    @Column(length = 1000)
    private String sourceUrl;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Builder
    private CandidateAppearance(Festival festival, LocalDate performanceDate, String stageName, LocalTime startTime,
                                LocalTime endTime, boolean endTimeEstimated, String sourceUrl) {
        this.festival = festival;
        this.performanceDate = performanceDate;
        this.stageName = stageName;
        this.startTime = startTime;
        this.endTime = endTime;
        this.endTimeEstimated = endTimeEstimated;
        this.sourceUrl = sourceUrl;
    }

    // ArtistCandidate.addAppearance만 부른다 — 양방향 연관을 한쪽에서만 맞추지 않게 한다
    void attachTo(ArtistCandidate candidate) {
        this.candidate = candidate;
    }

    /** 같은 내용의 새 기록 — 후보를 합칠 때 쓴다 */
    CandidateAppearance copy() {
        return new CandidateAppearance(festival, performanceDate, stageName, startTime, endTime, endTimeEstimated,
                sourceUrl);
    }

    public Long getFestivalId() {
        return festival.getId();
    }

    public String getFestivalTitle() {
        return festival.getTitle();
    }

    public AppearanceSlot slot() {
        return new AppearanceSlot(getFestivalId(), performanceDate, startTime);
    }

    /** 타임테이블로 옮길 수 있는 기록인지 — 라인업으로 입력한 기록은 날짜·시간이 없다 */
    public boolean hasTime() {
        return performanceDate != null && startTime != null;
    }
}
