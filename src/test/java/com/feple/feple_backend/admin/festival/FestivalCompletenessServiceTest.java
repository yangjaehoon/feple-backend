package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import com.feple.feple_backend.ticketlink.repository.FestivalTicketLinkRepository;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalCompletenessServiceTest {

    @Mock ArtistFestivalRepository artistFestivalRepository;
    @Mock TimetableRepository timetableRepository;
    @Mock FestivalTicketLinkRepository ticketLinkRepository;
    @InjectMocks FestivalCompletenessService service;

    @Test
    void 페스티벌마다_빠진_정보를_계산한다() {
        given(artistFestivalRepository.findFestivalIdsWithLineup()).willReturn(Set.of(1L, 2L));
        given(timetableRepository.findFestivalIdsWithEntries()).willReturn(Set.of(1L));
        given(ticketLinkRepository.findFestivalIdsWithLinks()).willReturn(Set.of(2L));
        FestivalResponseDto full = FestivalResponseDto.builder().id(1L).latitude(37.5).longitude(127.0)
                .posterUrl("https://img.example/p.jpg").build();
        FestivalResponseDto sparse = FestivalResponseDto.builder().id(2L).latitude(37.5).build();

        Map<Long, FestivalCompleteness> result = service.of(List.of(full, sparse));

        assertThat(result.get(1L).missing()).containsExactly(FestivalGap.NO_TICKET_LINK);
        assertThat(result.get(2L).missing())
                .containsExactly(FestivalGap.NO_TIMETABLE, FestivalGap.NO_COORDINATES, FestivalGap.NO_POSTER);
    }
}
