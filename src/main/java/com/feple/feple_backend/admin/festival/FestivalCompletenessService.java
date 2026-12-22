package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import com.feple.feple_backend.ticketlink.repository.FestivalTicketLinkRepository;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 페스티벌마다 빠진 정보(라인업·타임테이블·예매 링크·좌표·포스터)를 계산한다. 페스티벌 수와 관계없이 쿼리 세 번으로
 * 끝나도록 "있는 페스티벌 id"를 한 번에 읽어 둔다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FestivalCompletenessService {

    private final ArtistFestivalRepository artistFestivalRepository;
    private final TimetableRepository timetableRepository;
    private final FestivalTicketLinkRepository ticketLinkRepository;

    /** 페스티벌 id → 빠진 정보 */
    public Map<Long, FestivalCompleteness> of(Collection<FestivalResponseDto> festivals) {
        Set<Long> withLineup = artistFestivalRepository.findFestivalIdsWithLineup();
        Set<Long> withTimetable = timetableRepository.findFestivalIdsWithEntries();
        Set<Long> withLinks = ticketLinkRepository.findFestivalIdsWithLinks();
        return festivals.stream().collect(Collectors.toMap(FestivalResponseDto::getId, festival -> {
            Set<FestivalGap> gaps = EnumSet.noneOf(FestivalGap.class);
            if (!withLineup.contains(festival.getId())) gaps.add(FestivalGap.NO_LINEUP);
            if (!withTimetable.contains(festival.getId())) gaps.add(FestivalGap.NO_TIMETABLE);
            if (!withLinks.contains(festival.getId())) gaps.add(FestivalGap.NO_TICKET_LINK);
            if (festival.getLatitude() == null || festival.getLongitude() == null) gaps.add(FestivalGap.NO_COORDINATES);
            if (festival.getPosterUrl() == null) gaps.add(FestivalGap.NO_POSTER);
            return new FestivalCompleteness(gaps);
        }, (first, second) -> first));
    }
}
