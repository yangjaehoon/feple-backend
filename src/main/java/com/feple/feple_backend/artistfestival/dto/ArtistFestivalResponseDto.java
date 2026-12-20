package com.feple.feple_backend.artistfestival.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ArtistFestivalResponseDto {
    private Long artistFestivalId;

    private Long artistId;
    private String artistName;
    private String artistNameEn;
    private String artistGenre;
    private String profileImageUrl;

    private Integer lineupOrder;
    private String stageName;
    /** performanceDates의 첫 날짜 — 화면에 대표로 표시할 단일 날짜. 날짜 미정이면 null. */
    private String performanceDate;
    /** 등록된 출연일과 타임테이블 날짜를 합친 모든 출연일(중복 없이 이른 날짜순). */
    private List<String> performanceDates;
    /** 관리자 화면 전용 — 출연일별 스테이지. */
    @JsonIgnore
    private List<PerformanceDayDto> days;

    /** 관리자 라인업 그리드에 그릴 행. 날짜 미정이면 바로 입력할 수 있게 빈 행 하나를 준다. */
    @JsonIgnore
    public List<PerformanceDayDto> getEditableDays() {
        return (days == null || days.isEmpty())
                ? List.of(new PerformanceDayDto(null, stageName, false))
                : days;
    }

}
