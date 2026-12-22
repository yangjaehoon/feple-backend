package com.feple.feple_backend.artistcandidate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.service.PerformanceKey;
import com.feple.feple_backend.timetable.service.TimetableService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

@ExtendWith(MockitoExtension.class)
class CandidateAppearanceTransferTest {

    @Mock FestivalRepository festivalRepository;
    @Mock ArtistFestivalService artistFestivalService;
    @Mock TimetableService timetableService;
    @Mock AdminReviewService adminReviewService;
    @Mock CacheManager cacheManager;
    @Mock Cache timetableCache;
    @InjectMocks CandidateAppearanceTransfer transfer;
    @Captor ArgumentCaptor<TimetableEntryRequestDto> requests;

    private final Festival rockFestival = Festival.builder().id(1L).title("락페").build();
    private final Festival jazzFestival = Festival.builder().id(2L).title("재즈페").build();
    private final CandidateAppearanceTransfer.Target target = new CandidateAppearanceTransfer.Target(10L, "새밴드");

    @BeforeEach
    void setUp() {
        lenient().when(festivalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rockFestival));
        lenient().when(festivalRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(jazzFestival));
        lenient().when(artistFestivalService.getArtistFestivals(anyLong())).thenReturn(List.of());
        lenient().when(timetableService.getPerformanceKeys(anyLong())).thenAnswer(invocation -> new HashSet<PerformanceKey>());
    }

    private static CandidateAppearance timed(Festival festival, LocalTime start, LocalTime end, boolean estimated) {
        return CandidateAppearance.builder().festival(festival).performanceDate(LocalDate.of(2026, 8, 7))
                .stageName("Main").startTime(start).endTime(end).endTimeEstimated(estimated)
                .sourceUrl("https://src.example").build();
    }

    @Test
    void 출연_기록을_라인업과_타임테이블로_옮기고_알림은_보내지_않는다() {
        CandidateAppearanceTransfer.Outcome outcome = transfer.transfer(target, List.of(
                timed(rockFestival, LocalTime.of(19, 0), LocalTime.of(19, 40), true),
                CandidateAppearance.builder().festival(jazzFestival).build()));
        List<Row> rows = outcome.rows();

        assertThat(rows).extracting(Row::status).containsExactly(Status.ADDED, Status.ADDED);
        then(artistFestivalService).should().linkArtistsWithoutNotification(1L, List.of(10L),
                Map.of(10L, List.of(LocalDate.of(2026, 8, 7))));
        then(artistFestivalService).should().linkArtistsWithoutNotification(2L, List.of(10L), Map.of(10L, List.of()));
        then(artistFestivalService).should(never()).linkArtistsToFestival(any(), any(), any());
        then(timetableService).should(times(1)).createEntry(eq(rockFestival), requests.capture());
        TimetableEntryRequestDto request = requests.getValue();
        assertThat(request.getArtistName()).isEqualTo("새밴드");
        assertThat(request.getStageName()).isEqualTo("Main");
        // 추정한 종료 시간은 비워서 넘겨 타임테이블에도 "종료 추정"으로 남게 한다
        assertThat(request.getEndTime()).isNull();
        then(adminReviewService).should().markNeedsReview(AdminReviewTarget.LINEUP, 1L, "https://src.example");
        assertThat(outcome.reviewFestivals()).containsExactly(rockFestival.getTitle(), jazzFestival.getTitle());
    }

    @Test
    void 라인업에_이미_있고_공연도_모두_건너뛰면_검수_필요로_표시하지_않는다() {
        given(artistFestivalService.getArtistFestivals(1L)).willReturn(List.of(ArtistFestivalResponseDto.builder()
                .artistId(10L).performanceDates(List.of("2026-08-07")).build()));
        given(timetableService.getPerformanceKeys(1L)).willReturn(new HashSet<>(Set.of(
                PerformanceKey.of(LocalDate.of(2026, 8, 7), "새밴드", LocalTime.of(19, 0)))));

        CandidateAppearanceTransfer.Outcome outcome =
                transfer.transfer(target, List.of(timed(rockFestival, LocalTime.of(19, 0), null, false)));

        assertThat(outcome.rows()).extracting(Row::status).containsExactly(Status.SKIPPED);
        assertThat(outcome.reviewFestivals()).isEmpty();
        then(adminReviewService).should(never()).markNeedsReview(any(), any(), any());
    }

    @Test
    void 공연은_모두_건너뛰어도_라인업에_새로_넣었으면_검수_필요로_표시한다() {
        given(timetableService.getPerformanceKeys(1L)).willReturn(new HashSet<>(Set.of(
                PerformanceKey.of(LocalDate.of(2026, 8, 7), "새밴드", LocalTime.of(19, 0)))));

        CandidateAppearanceTransfer.Outcome outcome =
                transfer.transfer(target, List.of(timed(rockFestival, LocalTime.of(19, 0), null, false)));

        assertThat(outcome.rows()).extracting(Row::status).containsExactly(Status.SKIPPED);
        assertThat(outcome.reviewFestivals()).containsExactly(rockFestival.getTitle());
        then(adminReviewService).should().markNeedsReview(AdminReviewTarget.LINEUP, 1L, "https://src.example");
    }

    @Test
    void 같은_날짜와_시작_시간의_공연이_이미_있으면_그_기록만_건너뛴다() {
        Set<PerformanceKey> existing = new HashSet<>(Set.of(
                PerformanceKey.of(LocalDate.of(2026, 8, 7), "새 밴드", LocalTime.of(19, 0))));
        given(timetableService.getPerformanceKeys(1L)).willReturn(existing);

        List<Row> rows = transfer.transfer(target, List.of(
                timed(rockFestival, LocalTime.of(19, 0), LocalTime.of(20, 0), false),
                timed(rockFestival, LocalTime.of(22, 0), LocalTime.of(23, 0), false))).rows();

        assertThat(rows).extracting(Row::status).containsExactly(Status.SKIPPED, Status.ADDED);
        assertThat(rows.get(0).detail()).isEqualTo(CandidateAppearanceTransfer.TIMETABLE_CONFLICT);
        then(timetableService).should(times(1)).createEntry(eq(rockFestival), requests.capture());
        assertThat(requests.getValue().getEndTime()).isEqualTo(LocalTime.of(23, 0));
    }

    @Test
    void 옮긴_페스티벌의_타임테이블_캐시를_지운다() {
        given(cacheManager.getCache("timetable")).willReturn(timetableCache);

        transfer.transfer(target, List.of(timed(rockFestival, LocalTime.of(19, 0), null, false),
                CandidateAppearance.builder().festival(jazzFestival).build()));

        // 트랜잭션 밖이라 바로 지운다(트랜잭션 안에서는 커밋한 뒤 지운다)
        then(timetableCache).should().evict(1L);
        then(timetableCache).should().evict(2L);
    }

    @Test
    void 삭제된_페스티벌의_기록은_옮기지_않는다() {
        rockFestival.softDelete();

        List<Row> rows = transfer.transfer(target, List.of(timed(rockFestival, LocalTime.of(19, 0), null, false))).rows();

        assertThat(rows).extracting(Row::status).containsExactly(Status.SKIPPED);
        then(artistFestivalService).should(never()).linkArtistsWithoutNotification(any(), any(), any());
        then(timetableService).should(never()).createEntry(any(Festival.class), any());
    }
}
