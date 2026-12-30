package com.feple.feple_backend.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistcandidate.dto.AppearanceFields;
import com.feple.feple_backend.artistcandidate.dto.CandidateRecordOutcome;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.artistcandidate.service.CandidateAppearanceBatch;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.service.StageService;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TimetableBulkServiceTest {

    @Mock TimetableService timetableService;
    @Mock StageService stageService;
    @Mock ArtistFestivalService artistFestivalService;
    @Mock ArtistRepository artistRepository;
    @Mock FestivalRepository festivalRepository;
    @Mock TimetableRepository timetableRepository;
    @Mock AdminReviewService adminReviewService;
    @Mock ArtistCandidateService artistCandidateService;
    @Mock CandidateAppearanceBatch candidateBatch;
    @Captor ArgumentCaptor<TimetableEntryRequestDto> requests;

    private TimetableBulkService service;

    private final Festival festival = Festival.builder().id(7L).title("락페")
            .startDate(LocalDate.of(2026, 8, 7)).endDate(LocalDate.of(2026, 8, 9)).build();

    @BeforeEach
    void setUp() {
        service = new TimetableBulkService(timetableService, stageService, artistFestivalService, artistRepository,
                new TimetableBulkWriter(festivalRepository, timetableRepository, timetableService, artistFestivalService,
                        adminReviewService, stageService, artistCandidateService), artistCandidateService);
        given(timetableService.getFestivalOrThrow(7L)).willReturn(festival);
        given(festivalRepository.findByIdForUpdate(7L)).willReturn(Optional.of(festival));
        given(stageService.getStages(7L)).willReturn(List.of(
                Stage.builder().id(1L).name("Main Stage").build(),
                Stage.builder().id(2L).name("Sub").build(), Stage.builder().id(3L).name("Sub").build()));
        lenient().when(timetableRepository.findByFestivalIdWithStage(7L)).thenReturn(List.of());
        given(artistRepository.findAllWithAliases()).willReturn(List.of(
                Artist.builder().id(1L).name("아이유").nameEn("IU").aliases(List.of("이지은")).build(),
                Artist.builder().id(2L).name("하루").nameEn("Haru").build(),
                Artist.builder().id(3L).name("하루").build(),
                Artist.builder().id(4L).name("Earth, Wind & Fire").build()));
        given(artistFestivalService.getArtistFestivals(7L))
                .willReturn(List.of(ArtistFestivalResponseDto.builder().artistId(3L).artistName("하루").build()));
    }

    private static TimetableBulkService.BulkInput input(String text, String sourceUrl) {
        return new TimetableBulkService.BulkInput(text, sourceUrl, false, false);
    }

    private static List<Status> statuses(BulkResult result) {
        return result.rows().stream().map(BulkResult.Row::status).toList();
    }

    @Test
    void 이름_영문명_별명으로_찾고_라인업에_추가한_뒤_공연을_저장한다() {
        BulkResult result = service.addEntries(7L, input("날짜,스테이지,아티스트,시작,종료\n2026-08-07,main stage,iu,19:00,20:00\n2026.8.8\t\t이지은\t9:30", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.ADDED, Status.ADDED);
        assertThat(result.rows().get(1).detail()).contains("09:30 ~ 10:10 (종료 추정)", "스테이지 미지정");
        then(artistFestivalService).should().linkArtistsToFestival(7L, List.of(1L));
        then(adminReviewService).should().markNeedsReview(AdminReviewTarget.LINEUP, 7L, "https://src.example");
        ArgumentCaptor<LocalDateTime> inputAt = ArgumentCaptor.forClass(LocalDateTime.class);
        then(timetableService).should(times(2)).createEntry(eq(festival), requests.capture(), inputAt.capture());
        // 같은 입력 건의 공연은 같은 입력 시각을 받아 나중에 한꺼번에 지울 수 있다
        assertThat(inputAt.getAllValues()).doesNotContainNull().containsOnly(inputAt.getValue());
        assertThat(requests.getAllValues()).extracting(TimetableEntryRequestDto::getArtistName).containsOnly("아이유");
        assertThat(requests.getAllValues().get(0).getStageName()).isEqualTo("Main Stage");
        assertThat(requests.getAllValues().get(1).getEndTime()).isNull();
    }

    @Test
    void 이미_있는_공연은_건너뛰고_같은_날_다른_시간은_추가한다() {
        given(timetableRepository.findByFestivalIdWithStage(7L)).willReturn(List.of(TimetableEntry.builder()
                .artistName("아이유").festivalDate(LocalDate.of(2026, 8, 7))
                .startTime(LocalTime.of(19, 0)).endTime(LocalTime.of(20, 0)).build()));

        BulkResult result = service.addEntries(7L, input("2026-08-07,,아이유,19:00\n2026-08-07,,아이유,22:00\n2026-08-07,,아이유,22:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.SKIPPED, Status.ADDED, Status.SKIPPED);
    }

    @Test
    void 별명으로_적어도_같은_아티스트_같은_시간_같은_스테이지면_건너뛰고_스테이지가_다르면_실패로_알린다() {
        given(timetableRepository.findByFestivalIdWithStage(7L)).willReturn(List.of(TimetableEntry.builder()
                .artistName("아이유").stageName("Main Stage").festivalDate(LocalDate.of(2026, 8, 7))
                .startTime(LocalTime.of(19, 0)).endTime(LocalTime.of(20, 0)).build()));

        BulkResult result = service.addEntries(7L, input(
                "2026-08-07,main stage,이지은,19:00\n2026-08-07,,IU,19:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.SKIPPED, Status.FAILED);
        assertThat(result.rows().get(0).detail()).contains("이미 등록된 공연", "아이유", "Main Stage");
        assertThat(result.rows().get(1).detail()).contains("다른 스테이지", "등록: Main Stage", "입력: 스테이지 미지정");
        then(timetableService).should(never()).createEntry(any(Festival.class), any(), any());
    }

    @Test
    void 한_슬롯의_여러_팀을_묶어_적으면_팀마다_공연을_넣고_팀마다_결과를_보여준다() {
        BulkResult result = service.addEntries(7L, input(String.join("\n",
                "2026-08-07,main stage,\"아이유, 하루, 모르는가수\",21:00,22:00",
                "2026-08-08\tMain Stage\t이지은, 하루\t18:00"), "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.ADDED, Status.ADDED, Status.FAILED, Status.ADDED, Status.ADDED);
        // 실패한 팀만 입력칸에 다시 채워도 읽히도록 팀마다 한 줄로 다시 쓴다
        assertThat(result.rows()).extracting(BulkResult.Row::input).containsExactly(
                "2026-08-07, main stage, 아이유, 21:00, 22:00",
                "2026-08-07, main stage, 하루, 21:00, 22:00",
                "2026-08-07, main stage, 모르는가수, 21:00, 22:00",
                "2026-08-08, Main Stage, 이지은, 18:00",
                "2026-08-08, Main Stage, 하루, 18:00");
        assertThat(result.rows().get(2).detail()).contains("등록되지 않은 아티스트");
        then(artistFestivalService).should().linkArtistsToFestival(7L, List.of(1L, 3L));
        then(timetableService).should(times(4)).createEntry(eq(festival), requests.capture(), any(LocalDateTime.class));
        assertThat(requests.getAllValues()).extracting(TimetableEntryRequestDto::getArtistName)
                .containsExactly("아이유", "하루", "아이유", "하루");
    }

    @Test
    void 쉼표가_든_이름이_등록돼_있으면_한_팀으로_본다() {
        BulkResult result = service.addEntries(7L, input("2026-08-07,,\"Earth, Wind & Fire\",19:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.ADDED);
        assertThat(result.rows().get(0).input()).isEqualTo("2026-08-07,,\"Earth, Wind & Fire\",19:00");
    }

    @Test
    void 여러_팀을_따옴표_없이_적으면_묶어_적으라고_알린다() {
        BulkResult result = service.addEntries(7L, input("2026-08-07,,아이유, 하루,21:00,22:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.FAILED);
        assertThat(result.rows().get(0).detail()).contains("큰따옴표로 묶어");
        then(timetableService).should(never()).createEntry(any(Festival.class), any(), any());
    }

    @Test
    void 이름이_같은_아티스트는_라인업에_있는_쪽으로_정한다() {
        BulkResult result = service.addEntries(7L, input("2026-08-07,,하루,19:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.ADDED);
        then(artistFestivalService).should().linkArtistsToFestival(7L, List.of(3L));
    }

    @Test
    void 영문명으로_찾은_아티스트와_이름이_같은_다른_사람이_라인업에_있으면_그_줄만_거부한다() {
        BulkResult result = service.addEntries(7L, input("2026-08-07,,Haru,19:00\n2026-08-07,,아이유,19:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.FAILED, Status.ADDED);
        assertThat(result.rows().get(0).detail()).contains("이름이 같은 아티스트");
    }

    @Test
    void 자정은_종료_시간으로만_24시로_적을_수_있다() {
        BulkResult result = service.addEntries(7L, input("2026-08-07,,아이유,23:00,24:00\n2026-08-07,,아이유,24:00", "https://src.example"));

        assertThat(statuses(result)).containsExactly(Status.ADDED, Status.FAILED);
        assertThat(result.rows().get(0).detail()).contains("23:00 ~ 00:00");
    }

    @Test
    void 잘못된_줄은_이유를_알리고_저장하지_않는다() {
        BulkResult result = service.addEntries(7L, input(String.join("\n",
                "8월 7일,,아이유,19:00",
                "2026-08-10,,아이유,19:00",
                "2026-08-07,없는무대,아이유,19:00",
                "2026-08-07,sub,아이유,19:00",
                "2026-08-07,,모르는가수,19:00",
                "2026-08-07,,아이유,저녁",
                "2026-08-07,,아이유,11:00,10:00"), "https://src.example"));

        assertThat(statuses(result)).containsOnly(Status.FAILED);
        assertThat(result.rows()).extracting(BulkResult.Row::detail).satisfiesExactly(
                detail -> assertThat(detail).contains("형식으로 입력"),
                detail -> assertThat(detail).contains("기간이 아닌"),
                detail -> assertThat(detail).contains("없는무대", "Main Stage", TimetableBulkService.CREATE_MISSING_STAGES_LABEL),
                detail -> assertThat(detail).contains("이름이 같은 스테이지"),
                detail -> assertThat(detail).contains("등록되지 않은 아티스트"),
                detail -> assertThat(detail).contains("시작 시간"),
                detail -> assertThat(detail).contains("종료 시간은 시작 시간보다"));
        then(timetableService).should(never()).createEntry(any(Festival.class), any(), any());
        then(artistFestivalService).should(never()).linkArtistsToFestival(any(), any());
    }

    @Test
    void 선택하면_없는_스테이지를_한_번만_만들고_새_스테이지로_표시한다() {
        given(stageService.createStage(7L, "Beach")).willReturn(Stage.builder().id(9L).name("Beach").build());

        BulkResult result = service.addEntries(7L, new TimetableBulkService.BulkInput(String.join("\n",
                "2026-08-07,Beach,아이유,19:00",
                "2026-08-07,beach ,아이유,21:00",
                "2026-08-07,Pool,모르는가수,19:00",
                "2026-08-08,main stage,아이유,19:00"), null, true, false));

        assertThat(statuses(result)).containsExactly(Status.ADDED, Status.ADDED, Status.FAILED, Status.ADDED);
        assertThat(result.rows().get(0).detail()).contains("Beach (새 스테이지)");
        assertThat(result.rows().get(3).detail()).doesNotContain("새 스테이지");
        // 실패한 줄의 스테이지(Pool)는 만들지 않는다
        then(stageService).should().createStage(7L, "Beach");
        then(stageService).should(never()).createStage(7L, "Pool");
        then(timetableService).should(times(3)).createEntry(eq(festival), requests.capture(), any(LocalDateTime.class));
        assertThat(requests.getAllValues()).extracting(TimetableEntryRequestDto::getStageName)
                .containsExactly("Beach", "Beach", "Main Stage");
    }

    @Test
    void 새_스테이지_이름이_너무_길면_그_줄만_거부한다() {
        BulkResult result = service.addEntries(7L, new TimetableBulkService.BulkInput(
                "2026-08-07," + "가".repeat(StageService.MAX_NAME_LENGTH + 1) + ",아이유,19:00", null, true, false));

        assertThat(statuses(result)).containsExactly(Status.FAILED);
        then(stageService).should(never()).createStage(any(), any());
    }

    private static TimetableBulkService.BulkInput candidateInput(String text) {
        return new TimetableBulkService.BulkInput(text, "https://src.example", false, true);
    }

    @Test
    void 후보_저장을_선택하면_등록되지_않은_아티스트의_줄을_후보_출연_기록으로_저장한다() {
        given(artistCandidateService.startBatch(festival)).willReturn(candidateBatch);
        given(candidateBatch.record(eq("모르는가수"), any())).willReturn(new CandidateRecordOutcome("모르는가수", 2, true));

        BulkResult result = service.addEntries(7L, candidateInput("2026-08-07,main stage,모르는가수,19:00,20:00"));

        assertThat(statuses(result)).containsExactly(Status.CANDIDATE);
        assertThat(result.rows().get(0).detail()).contains("후보로 저장: 모르는가수 (현재 2회)", "19:00 ~ 20:00", "Main Stage");
        then(candidateBatch).should().record("모르는가수", new AppearanceFields(LocalDate.of(2026, 8, 7), "Main Stage",
                LocalTime.of(19, 0), LocalTime.of(20, 0), false, "https://src.example"));
        then(timetableService).should(never()).createEntry(any(Festival.class), any(), any());
        then(artistFestivalService).should(never()).linkArtistsToFestival(any(), any());
    }

    @Test
    void 후보_줄과_아티스트_줄이_섞여도_입력한_순서대로_결과를_보여준다() {
        given(artistCandidateService.startBatch(festival)).willReturn(candidateBatch);
        given(candidateBatch.record(eq("모르는가수"), any())).willReturn(new CandidateRecordOutcome("모르는가수", 1, true));

        BulkResult result = service.addEntries(7L, candidateInput(
                "2026-08-07,,아이유,19:00\n2026-08-07,,모르는가수,18:00\n2026-08-08,,아이유,19:00"));

        assertThat(statuses(result)).containsExactly(Status.ADDED, Status.CANDIDATE, Status.ADDED);
        assertThat(result.getSummary()).contains("후보 저장 1건");
        then(timetableService).should(times(2)).createEntry(eq(festival), any(), any(LocalDateTime.class));
    }

    @Test
    void 이미_저장된_후보_기록은_건너뜀으로_표시한다() {
        given(artistCandidateService.startBatch(festival)).willReturn(candidateBatch);
        given(candidateBatch.record(eq("모르는가수"), any())).willReturn(new CandidateRecordOutcome("모르는가수", 1, false));

        BulkResult result = service.addEntries(7L, candidateInput("2026-08-07,,모르는가수,18:00"));

        assertThat(statuses(result)).containsExactly(Status.SKIPPED);
        assertThat(result.rows().get(0).detail()).contains("이미 저장된 후보 출연 기록", "현재 1회");
    }

    @Test
    void 종료_시간을_비운_후보_기록은_추정한_종료_시간으로_저장한다() {
        given(artistCandidateService.startBatch(festival)).willReturn(candidateBatch);
        given(candidateBatch.record(eq("모르는가수"), any())).willReturn(new CandidateRecordOutcome("모르는가수", 1, true));

        service.addEntries(7L, candidateInput("2026-08-07,,모르는가수,18:00"));

        then(candidateBatch).should().record("모르는가수", new AppearanceFields(LocalDate.of(2026, 8, 7), null,
                LocalTime.of(18, 0), LocalTime.of(18, 40), true, "https://src.example"));
    }

    @Test
    void 후보_저장을_선택하지_않으면_체크박스_이름과_함께_거부한다() {
        BulkResult result = service.addEntries(7L, input("2026-08-07,,모르는가수,18:00", null));

        assertThat(statuses(result)).containsExactly(Status.FAILED);
        assertThat(result.rows().get(0).detail()).contains(ArtistCandidateService.SAVE_UNREGISTERED_LABEL);
        then(artistCandidateService).should(never()).startBatch(any());
    }
}
