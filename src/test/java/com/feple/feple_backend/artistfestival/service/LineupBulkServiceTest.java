package com.feple.feple_backend.artistfestival.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistcandidate.dto.AppearanceFields;
import com.feple.feple_backend.artistcandidate.dto.CandidateRecordOutcome;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.artistcandidate.service.CandidateAppearanceBatch;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LineupBulkServiceTest {

    @Mock FestivalRepository festivalRepository;
    @Mock ArtistRepository artistRepository;
    @Mock ArtistFestivalService artistFestivalService;
    @Mock ArtistCandidateService artistCandidateService;
    @Mock AdminReviewService adminReviewService;
    @Mock CandidateAppearanceBatch candidateBatch;
    @InjectMocks LineupBulkService service;

    private static final LocalDate DAY1 = LocalDate.of(2026, 8, 7);
    private static final LocalDate DAY2 = LocalDate.of(2026, 8, 8);

    private final Festival festival = Festival.builder().id(7L).title("락페")
            .startDate(DAY1).endDate(LocalDate.of(2026, 8, 9)).build();

    @BeforeEach
    void setUp() {
        lenient().when(festivalRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(festival));
        lenient().when(artistRepository.findAllWithAliases()).thenReturn(List.of(
                Artist.builder().id(1L).name("아이유").nameEn("IU").build(),
                Artist.builder().id(2L).name("잔나비").build()));
        // 잔나비는 이미 DAY1에 출연한다
        lenient().when(artistFestivalService.getArtistFestivals(7L)).thenReturn(List.of(ArtistFestivalResponseDto.builder()
                .artistId(2L).artistName("잔나비").performanceDates(List.of(DAY1.toString())).build()));
    }

    private static LineupBulkService.BulkInput input(String text, boolean saveCandidates) {
        return new LineupBulkService.BulkInput(text, "https://src.example", saveCandidates);
    }

    private static List<Status> statuses(BulkResult result) {
        return result.rows().stream().map(BulkResult.Row::status).toList();
    }

    @Test
    void 날짜와_아티스트로_라인업을_추가하고_이미_있는_출연일은_건너뛴다() {
        BulkResult result = service.addLineup(7L, input(String.join("\n",
                "날짜,아티스트", "2026-08-07,iu", "2026-08-08,아이유", "2026-08-07,잔나비", "2026.8.8\t잔나비", "2026-08-07,IU"), false));

        assertThat(statuses(result)).containsExactly(
                Status.ADDED, Status.ADDED, Status.SKIPPED, Status.ADDED, Status.SKIPPED);
        assertThat(result.rows().get(0).detail()).isEqualTo("라인업 추가: 아이유 · 2026-08-07");
        assertThat(result.rows().get(3).detail()).isEqualTo("출연일 추가: 잔나비 · 2026-08-08");
        then(artistFestivalService).should().linkArtistsToFestival(7L, List.of(1L, 2L),
                Map.of(1L, List.of(DAY1, DAY2), 2L, List.of(DAY2)));
        then(adminReviewService).should().markNeedsReview(AdminReviewTarget.LINEUP, 7L, "https://src.example");
    }

    @Test
    void 이름만_적은_줄은_날짜_미정으로_넣고_이미_라인업에_있으면_건너뛴다() {
        BulkResult result = service.addLineup(7L, input("아이유\n,잔나비", false));

        assertThat(statuses(result)).containsExactly(Status.ADDED, Status.SKIPPED);
        assertThat(result.rows().get(0).detail()).contains("날짜 미정");
        then(artistFestivalService).should().linkArtistsToFestival(7L, List.of(1L), Map.of(1L, List.of()));
    }

    @Test
    void 후보_저장을_선택하면_등록되지_않은_이름은_후보_출연_기록으로_저장한다() {
        given(artistCandidateService.startBatch(festival)).willReturn(candidateBatch);
        given(candidateBatch.record(eq("새밴드"), any())).willReturn(new CandidateRecordOutcome("새밴드", 3, true));

        BulkResult result = service.addLineup(7L, input("2026-08-07,새밴드", true));

        assertThat(statuses(result)).containsExactly(Status.CANDIDATE);
        assertThat(result.rows().get(0).detail()).isEqualTo("후보로 저장: 새밴드 (현재 3회) · 2026-08-07");
        then(candidateBatch).should().record("새밴드", AppearanceFields.lineup(DAY1, "https://src.example"));
        then(artistFestivalService).should(never()).linkArtistsToFestival(any(), anyList(), anyMap());
        then(adminReviewService).should(never()).markNeedsReview(any(), any(), any());
    }

    @Test
    void 날짜만_적은_제목_줄은_후보_이름으로_쓰지_않는다() {
        BulkResult result = service.addLineup(7L, input("아티스트\n2026-08-07\n2026-08-07,아이유", true));

        assertThat(statuses(result)).containsExactly(Status.FAILED, Status.ADDED);
        assertThat(result.rows().get(0).detail()).contains("아티스트를 입력");
        then(artistCandidateService).should(never()).startBatch(any());
    }

    @Test
    void http가_아닌_출처_URL이면_아무것도_저장하지_않는다() {
        assertThatThrownBy(() -> service.addLineup(7L,
                new LineupBulkService.BulkInput("2026-08-07,아이유", "javascript:alert(1)", true)))
                .isInstanceOf(InvalidRequestException.class);
        then(festivalRepository).should(never()).findByIdForUpdate(any());
    }

    @Test
    void 후보_저장을_선택하지_않으면_등록되지_않은_이름과_잘못된_날짜는_실패한다() {
        BulkResult result = service.addLineup(7L, input("2026-08-07,새밴드\n2026-08-20,아이유\n2026-08-07,", false));

        assertThat(statuses(result)).containsOnly(Status.FAILED);
        assertThat(result.rows()).extracting(BulkResult.Row::detail).satisfiesExactly(
                detail -> assertThat(detail).contains(ArtistCandidateService.SAVE_UNREGISTERED_LABEL),
                detail -> assertThat(detail).contains("기간이 아닌"),
                detail -> assertThat(detail).contains("아티스트를 입력"));
        then(artistCandidateService).should(never()).startBatch(any());
        then(artistFestivalService).should(never()).linkArtistsToFestival(any(), anyList(), anyMap());
    }

    @Test
    void 저장_확인용_건수는_출연일과_후보_출연_기록을_센다() {
        given(artistFestivalService.getArtistFestivals(8L)).willReturn(List.of(
                ArtistFestivalResponseDto.builder().artistId(1L).performanceDates(List.of("2026-08-07", "2026-08-08")).build(),
                ArtistFestivalResponseDto.builder().artistId(2L).build()));
        given(artistCandidateService.countAppearancesInFestival(8L)).willReturn(3);

        assertThat(service.countLineupEntries(8L)).isEqualTo(2 + 1 + 3);
    }
}
