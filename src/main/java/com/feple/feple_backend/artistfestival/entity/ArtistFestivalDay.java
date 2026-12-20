package com.feple.feple_backend.artistfestival.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 아티스트의 페스티벌 출연일 하루 — 여러 날 출연하면 ArtistFestival 하나에 여러 행이 달린다.
// 날짜는 바꾸지 않고 행을 지우고 새로 추가한다(ArtistFestival.replaceDays). 두 날짜를 맞바꾸는 UPDATE는
// 중간 상태에서 유니크 제약(artist_festival_id, performance_date)을 위반하기 때문이다.
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "artist_festival_day",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_afd_artist_festival_date", columnNames = {"artist_festival_id", "performance_date"})
    }
)
public class ArtistFestivalDay {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "artist_festival_id", nullable = false)
    private ArtistFestival artistFestival;

    @Column(nullable = false)
    private LocalDate performanceDate;

    private String stageName;

    // 타임테이블 저장으로 자동 등록된 날짜인지. 관리자가 직접 등록한 날짜(false)는 타임테이블 항목이
    // 지워지거나 옮겨져도 유지하고, 자동 등록된 날짜만 함께 정리한다.
    @Column(nullable = false)
    private boolean fromTimetable;

    ArtistFestivalDay(ArtistFestival artistFestival, LocalDate performanceDate, String stageName, boolean fromTimetable) {
        this.artistFestival = artistFestival;
        this.performanceDate = performanceDate;
        this.stageName = stageName;
        this.fromTimetable = fromTimetable;
    }

    void update(String stageName, boolean fromTimetable) {
        this.stageName = stageName;
        this.fromTimetable = fromTimetable;
    }
}
