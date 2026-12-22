package com.feple.feple_backend.artistcandidate.dto;

import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import com.feple.feple_backend.artistcandidate.entity.CandidateStatus;
import java.time.LocalDate;
import java.util.List;

/** 후보 목록·CSV의 한 줄. festivalTitles는 출연한 페스티벌 이름(중복 없이)이다. */
public record CandidateSummaryDto(Long id, String name, String nameEn, String aliases, CandidateStatus status,
                                  int festivalCount, int appearanceCount, LocalDate latestPerformanceDate,
                                  boolean readyToRegister, Long registeredArtistId, List<String> festivalTitles) {

    public static CandidateSummaryDto from(ArtistCandidate candidate) {
        return new CandidateSummaryDto(candidate.getId(), candidate.getName(), candidate.getNameEn(),
                candidate.getAliases(), candidate.getStatus(), candidate.getFestivalCount(),
                candidate.getAppearanceCount(), candidate.getLatestPerformanceDate(), candidate.isReadyToRegister(),
                candidate.getRegisteredArtistId(),
                candidate.getAppearances().stream().map(CandidateAppearance::getFestivalTitle).distinct().toList());
    }
}
