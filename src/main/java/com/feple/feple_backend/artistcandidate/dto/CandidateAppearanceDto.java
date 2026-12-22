package com.feple.feple_backend.artistcandidate.dto;

import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import java.time.LocalDate;
import java.time.LocalTime;

public record CandidateAppearanceDto(Long id, Long festivalId, String festivalTitle, LocalDate performanceDate,
                                     String stageName, LocalTime startTime, LocalTime endTime,
                                     boolean endTimeEstimated, String sourceUrl) {

    /** 화면에서 링크로 열어도 되는 출처(http·https만) */
    public String sourceLink() {
        return new AdminReviewDto(null, sourceUrl, null).sourceLink();
    }

    public static CandidateAppearanceDto from(CandidateAppearance appearance) {
        return new CandidateAppearanceDto(appearance.getId(), appearance.getFestivalId(),
                appearance.getFestivalTitle(), appearance.getPerformanceDate(), appearance.getStageName(),
                appearance.getStartTime(), appearance.getEndTime(), appearance.isEndTimeEstimated(),
                appearance.getSourceUrl());
    }
}
