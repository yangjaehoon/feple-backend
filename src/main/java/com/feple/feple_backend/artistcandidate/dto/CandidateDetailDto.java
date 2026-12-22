package com.feple.feple_backend.artistcandidate.dto;

import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import java.util.Comparator;
import java.util.List;

/** 후보 상세 화면. 출연 기록은 날짜순이며 날짜 미정 기록이 마지막에 온다. */
public record CandidateDetailDto(CandidateSummaryDto summary, List<CandidateAppearanceDto> appearances) {

    private static final Comparator<CandidateAppearance> BY_DATE = Comparator
            .comparing(CandidateAppearance::getPerformanceDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(CandidateAppearance::getStartTime, Comparator.nullsLast(Comparator.naturalOrder()));

    public static CandidateDetailDto from(ArtistCandidate candidate) {
        return new CandidateDetailDto(CandidateSummaryDto.from(candidate),
                candidate.getAppearances().stream().sorted(BY_DATE).map(CandidateAppearanceDto::from).toList());
    }
}
