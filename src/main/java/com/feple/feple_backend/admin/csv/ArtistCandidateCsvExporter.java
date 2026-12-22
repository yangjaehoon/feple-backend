package com.feple.feple_backend.admin.csv;

import com.feple.feple_backend.artistcandidate.dto.CandidateListQuery;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 후보 아티스트 목록을 화면과 같은 조건·순서로 내보낸다. */
@Component
@RequiredArgsConstructor
public class ArtistCandidateCsvExporter {

    private static final String FESTIVAL_DELIMITER = " / ";

    private final ArtistCandidateService artistCandidateService;

    public String buildCsv(CandidateListQuery query) {
        return CsvExporter.buildCsv("ID,이름,영어이름,별명,상태,출연페스티벌수,총출연건수,최근출연일,출연페스티벌,등록아티스트ID\n",
                artistCandidateService.search(query),
                c -> new Object[]{ c.id(), c.name(), c.nameEn(), c.aliases(), c.status().getLabel(),
                        c.festivalCount(), c.appearanceCount(), c.latestPerformanceDate(),
                        String.join(FESTIVAL_DELIMITER, c.festivalTitles()), c.registeredArtistId() });
    }
}
