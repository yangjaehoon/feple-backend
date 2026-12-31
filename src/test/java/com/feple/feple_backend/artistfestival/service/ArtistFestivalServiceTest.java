package com.feple.feple_backend.artistfestival.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.repository.ArtistFestivalSongRepository;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalCreateRequestDto;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.dto.ArtistNameOption;
import com.feple.feple_backend.artistfestival.dto.PerformanceDayDto;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.entity.ArtistFestivalDay;
import com.feple.feple_backend.artistfestival.entity.LineupUpdate;
import com.feple.feple_backend.artistfestival.event.ArtistAddedToFestivalEvent;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.global.KoreaClock;
import com.feple.feple_backend.global.exception.ConflictException;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.entity.TimetableEntryMember;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import com.feple.feple_backend.timetable.service.LineupDayChange;
import com.feple.feple_backend.timetable.service.TimetableSyncService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ArtistFestivalServiceTest {

    // CALLS_REAL_METHODS — ArtistFestivalRepository의 default 메서드(findByFestivalIdInGroupedByFestivalId)가
    // 실제 본문을 실행하도록 함(그래야 아래에서 findByFestivalIdInWithArtist만 스텁해도 그룹핑 결과가 나옴).
    // 나머지 추상 메서드는 기존처럼 스텁 안 하면 null/기본값 반환이라 동작에 영향 없음.
    @Mock(answer = Answers.CALLS_REAL_METHODS) ArtistFestivalRepository artistFestivalRepository;
    @Mock FestivalRepository festivalRepository;
    @Mock ArtistFestivalSongRepository artistFestivalSongRepository;
    @Mock ArtistRepository artistRepository;
    @Mock FileStorageService fileStorageService;
    @Mock TimetableRepository timetableRepository;
    @Mock TimetableSyncService timetableSyncService;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock KoreaClock koreaClock;

    @InjectMocks ArtistFestivalService service;

    private static final LocalDate DAY1 = LocalDate.of(2026, 8, 7);
    private static final LocalDate DAY2 = LocalDate.of(2026, 8, 8);
    private static final LocalDate DAY3 = LocalDate.of(2026, 8, 9);

    @BeforeEach
    void stubClock() {
        lenient().when(koreaClock.today()).thenReturn(LocalDate.now(KoreaClock.ZONE));
    }

    private Artist artist(Long id, String name) {
        return Artist.builder().id(id).name(name).nameEn(name + "_EN").build();
    }

    private Festival festival(Long id, LocalDate startDate) {
        return Festival.builder().id(id).title("펜타포트").titleEn("Pentaport").startDate(startDate).build();
    }

    private ArtistFestival artistFestival(Artist artist, Festival festival, LocalDate... performanceDates) {
        ArtistFestival af = ArtistFestival.builder().artist(artist).festival(festival).build();
        af.addMissingDays(List.of(performanceDates));
        return af;
    }

    private ArtistFestival artistFestivalWithId(Long id, String artistName, LocalDate... performanceDates) {
        ArtistFestival af = artistFestival(artist(id, artistName), festival(100L, null), performanceDates);
        ReflectionTestUtils.setField(af, "id", id);
        return af;
    }

    private TimetableEntry timetableEntry(String artistName, String stageName, LocalDate date) {
        return TimetableEntry.builder().artistName(artistName).stageName(stageName).festivalDate(date).build();
    }

    // 여러 팀이 함께 나오는 공연 — 대표 아티스트 crewName에 멤버들이 묶인다
    private TimetableEntry crewEntry(String crewName, String stageName, LocalDate date, String... memberNames) {
        TimetableEntry crew = timetableEntry(crewName, stageName, date);
        crew.replaceMembers(Arrays.stream(memberNames)
                .map(name -> TimetableEntryMember.builder().entry(crew).artistName(name).build())
                .toList());
        return crew;
    }

    // ── getArtistFestivals ──────────────────────────────────────────────────

    @Test
    void 아티스트_목록_조회_시_타임테이블에서_공연일자_매핑() {
        Artist artist = artist(1L, "아이유");
        ArtistFestival af = artistFestival(artist, festival(100L, null));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of(af));

        TimetableEntry entry = TimetableEntry.builder()
                .artistName("아이유").festivalDate(LocalDate.of(2026, 8, 1)).build();
        given(timetableRepository.findByFestivalIdWithStage(100L)).willReturn(List.of(entry));

        List<ArtistFestivalResponseDto> result = service.getArtistFestivals(100L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getPerformanceDate()).isEqualTo("2026-08-01");
    }

    @Test
    void 아티스트_목록_조회_크루_멤버도_크루_공연_날짜가_보인다() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of(af));
        given(timetableRepository.findByFestivalIdWithStage(100L))
                .willReturn(List.of(crewEntry("크루", "메인", DAY1, "아이유")));

        ArtistFestivalResponseDto result = service.getArtistFestivals(100L).get(0);

        assertThat(result.getPerformanceDates()).containsExactly(DAY1.toString());
    }

    @Test
    void 아티스트_목록_조회_출연일과_타임테이블_날짜를_중복없이_합친다() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null), DAY1, DAY3);
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of(af));
        given(timetableRepository.findByFestivalIdWithStage(100L)).willReturn(List.of(
                timetableEntry("아이유", "메인", DAY1),
                timetableEntry("아이유", "서브", DAY1),
                timetableEntry("아이유", "메인", DAY2)));

        ArtistFestivalResponseDto result = service.getArtistFestivals(100L).get(0);

        assertThat(result.getPerformanceDates())
                .containsExactly(DAY1.toString(), DAY2.toString(), DAY3.toString());
        assertThat(result.getPerformanceDate()).isEqualTo(DAY1.toString());
        assertThat(result.getDays()).containsExactly(
                new PerformanceDayDto(DAY1.toString(), "메인", true),
                new PerformanceDayDto(DAY2.toString(), "메인", true),
                new PerformanceDayDto(DAY3.toString(), null, false));
    }

    @Test
    void 아티스트_목록_조회_날짜_미정이면_편집용_빈_행_하나() {
        ArtistFestival af = ArtistFestival.builder().artist(artist(1L, "아이유")).festival(festival(100L, null))
                .stageName("메인").build();
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of(af));

        ArtistFestivalResponseDto result = service.getArtistFestivals(100L).get(0);

        assertThat(result.getPerformanceDates()).isEmpty();
        assertThat(result.getStageName()).isEqualTo("메인");
        assertThat(result.getEditableDays()).containsExactly(new PerformanceDayDto(null, "메인", false));
    }

    // ── computeTimetableCompleteMap ──────────────────────────────────────────

    @Test
    void festivalIds_비어있으면_빈_맵_반환() {
        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of());

        assertThat(result).isEmpty();
    }

    @Test
    void 참여_아티스트_전원이_날짜와_공연시간_모두_등록하면_true() {
        Artist iu = artist(1L, "아이유");
        Artist psy = artist(2L, "싸이");
        Festival festival = festival(100L, null);
        ArtistFestival af1 = artistFestival(iu, festival, LocalDate.of(2026, 8, 1));
        ArtistFestival af2 = artistFestival(psy, festival, LocalDate.of(2026, 8, 2));
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L)))
                .willReturn(List.of(af1, af2));
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of(
                TimetableEntry.builder().festival(festival).artistName("아이유")
                        .festivalDate(LocalDate.of(2026, 8, 1)).build(),
                TimetableEntry.builder().festival(festival).artistName("싸이")
                        .festivalDate(LocalDate.of(2026, 8, 2)).build()));

        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of(100L));

        assertThat(result).containsEntry(100L, true);
    }

    @Test
    void 참여날짜와_타임테이블_날짜가_다르면_false() {
        Artist iu = artist(1L, "아이유");
        Festival festival = festival(100L, null);
        ArtistFestival af = artistFestival(iu, festival, LocalDate.of(2026, 8, 1));
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L)))
                .willReturn(List.of(af));
        // 참여날짜는 8/1인데 타임테이블 항목은 8/2에 등록된 경우
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of(
                TimetableEntry.builder().festival(festival).artistName("아이유")
                        .festivalDate(LocalDate.of(2026, 8, 2)).build()));

        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of(100L));

        assertThat(result).containsEntry(100L, false);
    }

    @Test
    void 여러_날_출연자는_모든_출연일에_타임테이블이_있어야_완료() {
        Festival festival = festival(100L, null);
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L)))
                .willReturn(List.of(artistFestival(artist(1L, "아이유"), festival, DAY1, DAY3)));
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of(
                TimetableEntry.builder().festival(festival).artistName("아이유").festivalDate(DAY1).build()));

        assertThat(service.computeTimetableCompleteMap(List.of(100L))).containsEntry(100L, false);
    }

    @Test
    void 크루_멤버로_출연하는_날짜는_크루_공연이_있으면_완료() {
        Festival festival = festival(100L, null);
        TimetableEntry crew = TimetableEntry.builder().festival(festival).artistName("크루").festivalDate(DAY1).build();
        crew.replaceMembers(List.of(TimetableEntryMember.builder().entry(crew).artistName("아이유").build()));
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L)))
                .willReturn(List.of(artistFestival(artist(1L, "아이유"), festival, DAY1)));
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of(crew));

        assertThat(service.computeTimetableCompleteMap(List.of(100L))).containsEntry(100L, true);
    }

    @Test
    void 참여_아티스트_중_한_명이라도_참여날짜_없으면_false() {
        Artist iu = artist(1L, "아이유");
        Festival festival = festival(100L, null);
        ArtistFestival afWithoutDate = ArtistFestival.builder().artist(iu).festival(festival).build();
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L)))
                .willReturn(List.of(afWithoutDate));
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of(
                TimetableEntry.builder().festival(festival).artistName("아이유").build()));

        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of(100L));

        assertThat(result).containsEntry(100L, false);
    }

    @Test
    void 참여_아티스트_중_한_명이라도_타임테이블_항목_없으면_false() {
        Artist iu = artist(1L, "아이유");
        Artist psy = artist(2L, "싸이");
        Festival festival = festival(100L, null);
        ArtistFestival af1 = artistFestival(iu, festival, LocalDate.of(2026, 8, 1));
        ArtistFestival af2 = artistFestival(psy, festival, LocalDate.of(2026, 8, 2));
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L)))
                .willReturn(List.of(af1, af2));
        // 싸이는 타임테이블 항목이 없음
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of(
                TimetableEntry.builder().festival(festival).artistName("아이유").build()));

        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of(100L));

        assertThat(result).containsEntry(100L, false);
    }

    @Test
    void 참여_아티스트가_없으면_false() {
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of());
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L))).willReturn(List.of());

        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of(100L));

        assertThat(result).containsEntry(100L, false);
    }

    @Test
    void 여러_페스티벌을_한번에_계산해도_서로_섞이지_않음() {
        Artist iu = artist(1L, "아이유");
        Festival festival100 = festival(100L, null);
        Festival festival200 = festival(200L, null);
        ArtistFestival completeAf = artistFestival(iu, festival100, LocalDate.of(2026, 8, 1));
        ArtistFestival incompleteAf = ArtistFestival.builder().artist(iu).festival(festival200).build();
        given(artistFestivalRepository.findByFestivalIdInWithArtist(List.of(100L, 200L)))
                .willReturn(List.of(completeAf, incompleteAf));
        given(timetableRepository.findByFestivalIdInWithArtist(List.of(100L, 200L))).willReturn(List.of(
                TimetableEntry.builder().festival(festival100).artistName("아이유")
                        .festivalDate(LocalDate.of(2026, 8, 1)).build()));

        Map<Long, Boolean> result = service.computeTimetableCompleteMap(List.of(100L, 200L));

        assertThat(result).containsEntry(100L, true).containsEntry(200L, false);
    }

    // ── addArtistToFestival ───────────────────────────────────────────────

    @Test
    void 아티스트_추가_성공() {
        Festival festival = festival(100L, LocalDate.now().plusDays(10));
        Artist artist = artist(1L, "아이유");
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistRepository.findById(1L)).willReturn(Optional.of(artist));
        given(artistFestivalRepository.existsByFestivalIdAndArtistId(100L, 1L)).willReturn(false);
        ArtistFestival saved = mock(ArtistFestival.class);
        given(saved.getId()).willReturn(999L);
        given(artistFestivalRepository.save(any())).willReturn(saved);

        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        Long resultId = service.addArtistToFestival(100L, req);

        assertThat(resultId).isEqualTo(999L);
    }

    // 휴지통 페스티벌은 상세가 404라, 추가하면 팔로워가 열 수 없는 페스티벌의 라인업 알림을 받는다
    @Test
    void 휴지통_페스티벌에는_아티스트를_추가할_수_없다() {
        Festival trashed = festival(100L, LocalDate.now().plusDays(10));
        trashed.softDelete();
        given(festivalRepository.findById(100L)).willReturn(Optional.of(trashed));
        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        assertThatThrownBy(() -> service.addArtistToFestival(100L, req))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("휴지통에 있는 페스티벌");
        then(artistFestivalRepository).should(never()).save(any());
        then(eventPublisher).shouldHaveNoInteractions();
    }

    @Test
    void 휴지통_아티스트는_라인업에_추가할_수_없다() {
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival(100L, LocalDate.now().plusDays(10))));
        Artist trashed = artist(1L, "아이유");
        trashed.softDelete();
        given(artistRepository.findById(1L)).willReturn(Optional.of(trashed));
        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        assertThatThrownBy(() -> service.addArtistToFestival(100L, req))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(ArtistFestivalService.TRASHED_ARTIST_MESSAGE);
        then(artistFestivalRepository).should(never()).save(any());
        then(eventPublisher).shouldHaveNoInteractions();
    }

    @Test
    void 아티스트_추가_이미_참여중이면_예외() {
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival(100L, null)));
        given(artistRepository.findById(1L)).willReturn(Optional.of(artist(1L, "아이유")));
        given(artistFestivalRepository.existsByFestivalIdAndArtistId(100L, 1L)).willReturn(true);

        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        assertThatThrownBy(() -> service.addArtistToFestival(100L, req))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("이미 이 페스티벌에 참여 중인 아티스트입니다.");
    }

    @Test
    void 아티스트_추가_페스티벌_없으면_예외() {
        given(festivalRepository.findById(100L)).willReturn(Optional.empty());

        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        assertThatThrownBy(() -> service.addArtistToFestival(100L, req))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void 아티스트_추가_아티스트_없으면_예외() {
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival(100L, null)));
        given(artistRepository.findById(1L)).willReturn(Optional.empty());

        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        assertThatThrownBy(() -> service.addArtistToFestival(100L, req))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void 아티스트_추가_시작전_페스티벌이면_이벤트_발행() {
        // 프로덕션 코드(ArtistFestivalService)가 Asia/Seoul 기준으로 "오늘"을 계산하므로
        // 테스트도 동일 zone으로 맞춰야 CI 러너(UTC)에서 자정~오전9시(KST) 사이 실행 시
        // 날짜 경계에서 어긋나지 않는다
        Festival festival = festival(100L, LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1));
        Artist artist = artist(1L, "아이유");
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistRepository.findById(1L)).willReturn(Optional.of(artist));
        given(artistFestivalRepository.existsByFestivalIdAndArtistId(100L, 1L)).willReturn(false);
        given(artistFestivalRepository.save(any())).willReturn(artistFestival(artist, festival));

        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        service.addArtistToFestival(100L, req);

        then(eventPublisher).should().publishEvent(any(ArtistAddedToFestivalEvent.class));
    }

    @Test
    void 아티스트_추가_이미_시작한_페스티벌이면_이벤트_미발행() {
        Festival festival = festival(100L, LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1));
        Artist artist = artist(1L, "아이유");
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistRepository.findById(1L)).willReturn(Optional.of(artist));
        given(artistFestivalRepository.existsByFestivalIdAndArtistId(100L, 1L)).willReturn(false);
        given(artistFestivalRepository.save(any())).willReturn(artistFestival(artist, festival));

        ArtistFestivalCreateRequestDto req = new ArtistFestivalCreateRequestDto();
        req.setArtistId(1L);

        service.addArtistToFestival(100L, req);

        then(eventPublisher).should(never()).publishEvent(any());
    }

    // ── linkArtistsToFestival ─────────────────────────────────────────────

    @Test
    void 아티스트_일괄연결_빈리스트면_아무일도_안함() {
        service.linkArtistsToFestival(100L, List.of());

        then(festivalRepository).shouldHaveNoInteractions();
    }

    @Test
    void 아티스트_일괄연결_null이면_아무일도_안함() {
        service.linkArtistsToFestival(100L, null);

        then(festivalRepository).shouldHaveNoInteractions();
    }

    @Test
    void 아티스트_일괄연결_이미_참여중인_아티스트는_건너뛰고_계속() {
        Festival festival = festival(100L, null);
        Artist existingArtist = artist(1L, "아이유");
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L))
                .willReturn(List.of(artistFestival(existingArtist, festival)));
        given(artistRepository.findAllById(List.of(1L, 2L)))
                .willReturn(List.of(existingArtist, artist(2L, "뉴진스")));

        ArtistFestivalService.LinkArtistsResult result = service.linkArtistsToFestival(100L, List.of(1L, 2L));

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.duplicates()).isEqualTo(1);
        assertThat(result.errors()).isEqualTo(0);
        ArgumentCaptor<List<ArtistFestival>> captor = ArgumentCaptor.forClass(List.class);
        then(artistFestivalRepository).should().saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).getArtistId()).isEqualTo(2L);
    }

    @Test
    void 아티스트_일괄연결은_휴지통_페스티벌을_거부한다() {
        Festival trashed = festival(100L, LocalDate.now().plusDays(10));
        trashed.softDelete();
        given(festivalRepository.findById(100L)).willReturn(Optional.of(trashed));

        assertThatThrownBy(() -> service.linkArtistsToFestival(100L, List.of(1L)))
                .isInstanceOf(InvalidRequestException.class);
        then(artistFestivalRepository).should(never()).saveAll(any());
        then(eventPublisher).shouldHaveNoInteractions();
    }

    @Test
    void 아티스트_일괄연결은_휴지통_아티스트를_건너뛰고_알리지_않는다() {
        Festival festival = festival(100L, LocalDate.now().plusDays(10));
        Artist trashed = artist(1L, "아이유");
        trashed.softDelete();
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of());
        given(artistRepository.findAllById(List.of(1L, 2L))).willReturn(List.of(trashed, artist(2L, "뉴진스")));

        ArtistFestivalService.LinkArtistsResult result = service.linkArtistsToFestival(100L, List.of(1L, 2L));

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.errors()).isEqualTo(1);
        ArgumentCaptor<List<ArtistFestival>> captor = ArgumentCaptor.forClass(List.class);
        then(artistFestivalRepository).should().saveAll(captor.capture());
        assertThat(captor.getValue()).extracting(ArtistFestival::getArtistId).containsExactly(2L);
        then(eventPublisher).should(times(1)).publishEvent(any(Object.class));
    }

    @Test
    void 아티스트_일괄연결_존재하지않는_아티스트는_건너뛰고_계속() {
        Festival festival = festival(100L, null);
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of());
        // artistId=1은 findAllById 결과에 없음 → 존재하지 않는 아티스트로 취급
        given(artistRepository.findAllById(List.of(1L, 2L))).willReturn(List.of(artist(2L, "뉴진스")));

        ArtistFestivalService.LinkArtistsResult result = service.linkArtistsToFestival(100L, List.of(1L, 2L));

        assertThat(result.added()).isEqualTo(1);
        assertThat(result.errors()).isEqualTo(1);
        ArgumentCaptor<List<ArtistFestival>> captor = ArgumentCaptor.forClass(List.class);
        then(artistFestivalRepository).should().saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
    }

    @Test
    void 아티스트_일괄연결_날짜맵에_있는_아티스트만_performanceDate_설정() {
        // 라인업 OCR처럼 아티스트별 출연일을 함께 등록하는 3-파라미터 오버로드 —
        // 맵에 없는 아티스트는 날짜 없이 등록되고(이후 타임테이블 등록 시 보충), 있는 아티스트만 반영돼야 한다
        Festival festival = festival(100L, null);
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of());
        given(artistRepository.findAllById(List.of(1L, 2L)))
                .willReturn(List.of(artist(1L, "아이유"), artist(2L, "뉴진스")));

        service.linkArtistsToFestival(100L, List.of(1L, 2L), Map.of(1L, List.of(DAY1, DAY3)));

        ArgumentCaptor<List<ArtistFestival>> captor = ArgumentCaptor.forClass(List.class);
        then(artistFestivalRepository).should().saveAll(captor.capture());
        List<ArtistFestival> saved = captor.getValue();
        assertThat(saved.stream().filter(af -> af.getArtistId().equals(1L)).findFirst().orElseThrow().getPerformanceDates())
                .containsExactly(DAY1, DAY3);
        assertThat(saved.stream().filter(af -> af.getArtistId().equals(2L)).findFirst().orElseThrow().getPerformanceDates())
                .isEmpty();
    }

    @Test
    void 아티스트_일괄연결_이미_참여중이면_없는_날짜만_추가하고_스테이지는_유지() {
        Festival festival = festival(100L, null);
        Artist iu = artist(1L, "아이유");
        ArtistFestival existing = artistFestival(iu, festival);
        existing.registerDay(new LineupUpdate("메인", DAY1));
        given(festivalRepository.findById(100L)).willReturn(Optional.of(festival));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of(existing));
        given(artistRepository.findAllById(List.of(1L))).willReturn(List.of(iu));

        ArtistFestivalService.LinkArtistsResult result =
                service.linkArtistsToFestival(100L, List.of(1L), Map.of(1L, List.of(DAY1, DAY2)));

        assertThat(result.duplicates()).isEqualTo(1);
        assertThat(existing.getPerformanceDates()).containsExactly(DAY1, DAY2);
        assertThat(existing.getDays().get(0).getStageName()).isEqualTo("메인");
    }

    // ── updateArtistFestivalsBatch ──────────────────────────────────────────

    private ArtistFestivalService.BatchUpdateResult updateSingle(ArtistFestival af, LineupUpdate... lineups) {
        given(artistFestivalRepository.findAllById(Set.of(af.getId()))).willReturn(List.of(af));
        return service.updateArtistFestivalsBatch(100L, Map.of(af.getId(), List.of(lineups)));
    }

    private void allowAllStages() {
        given(timetableSyncService.canSyncStage(eq(100L), any(), any())).willReturn(true);
    }

    @Test
    void 라인업_일괄수정_빈맵이면_아무일도_안함() {
        ArtistFestivalService.BatchUpdateResult result = service.updateArtistFestivalsBatch(100L, Map.of());

        assertThat(result.success()).isEqualTo(0);
        assertThat(result.errors()).isEqualTo(0);
        then(artistFestivalRepository).shouldHaveNoInteractions();
    }

    @Test
    void 라인업_일괄수정_여러_날짜와_날짜별_스테이지를_저장() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1);
        allowAllStages();

        ArtistFestivalService.BatchUpdateResult result = updateSingle(af,
                new LineupUpdate("메인", DAY1, DAY1), new LineupUpdate("서브", DAY3));

        assertThat(result.success()).isEqualTo(1);
        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY3);
        assertThat(af.getDays()).extracting(ArtistFestivalDay::getStageName).containsExactly("메인", "서브");
    }

    @Test
    void 라인업_일괄수정_바꾼_날짜만_타임테이블에_전달() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1, DAY2);
        allowAllStages();

        updateSingle(af, new LineupUpdate(null, DAY1, DAY1), new LineupUpdate(null, DAY3, DAY2));

        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY3);
        then(timetableSyncService).should()
                .syncDays(100L, "아이유", List.of(new LineupDayChange(DAY2, DAY3, null)));
    }

    // 회귀: 출연일이 등록되지 않은 채 타임테이블만 이틀 치 있으면, 그리드를 그대로 저장했을 때
    // 모든 공연이 첫 날짜로 옮겨졌다.
    @Test
    void 라인업_일괄수정_타임테이블에만_있던_날짜를_그대로_저장하면_공연을_옮기지_않음() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유");
        given(timetableRepository.findByFestivalIdWithStage(100L)).willReturn(List.of(
                timetableEntry("아이유", "메인", DAY1), timetableEntry("아이유", "서브", DAY2)));
        allowAllStages();

        updateSingle(af, new LineupUpdate("메인", DAY1, DAY1), new LineupUpdate("서브", DAY2, DAY2));

        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY2);
        then(timetableSyncService).should(never()).syncDays(any(), any(), any());
    }

    @Test
    void 라인업_일괄수정_타임테이블이_있는_날짜를_지우면_거부() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1, DAY2);
        given(timetableRepository.findByFestivalIdWithStage(100L))
                .willReturn(List.of(timetableEntry("아이유", "메인", DAY2)));

        ArtistFestivalService.BatchUpdateResult result = updateSingle(af, new LineupUpdate(null, DAY1, DAY1));

        assertThat(result.errors()).isEqualTo(1);
        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY2);
    }

    // 회귀: 크루 공연으로만 나오는 멤버의 날짜를 그리드에서 바꾸면, 타임테이블은 대표 아티스트의 공연만
    // 옮기므로 그대로 남아 라인업과 어긋났다.
    @Test
    void 라인업_일괄수정_크루_멤버로만_나오는_날짜를_옮기면_거부() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1);
        given(timetableRepository.findByFestivalIdWithStage(100L))
                .willReturn(List.of(crewEntry("크루", "메인", DAY1, "아이유")));

        // 스테이지 확인은 통과시켜, 크루 날짜 검사만으로 거부되는지 본다(앞선 검사에서 걸리면 불리지 않는다)
        lenient().when(timetableSyncService.canSyncStage(eq(100L), any(), any())).thenReturn(true);

        ArtistFestivalService.BatchUpdateResult result = updateSingle(af, new LineupUpdate(null, DAY2, DAY1));

        assertThat(result.errors()).isEqualTo(1);
        assertThat(af.getPerformanceDates()).containsExactly(DAY1);
        then(timetableSyncService).should(never()).syncDays(any(), any(), any());
    }

    @Test
    void 라인업_일괄수정_크루_멤버로만_나오는_날짜를_지우면_거부() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1, DAY2);
        given(timetableRepository.findByFestivalIdWithStage(100L))
                .willReturn(List.of(crewEntry("크루", "메인", DAY1, "아이유")));

        // 스테이지 확인은 통과시켜, 크루 날짜 검사만으로 거부되는지 본다(앞선 검사에서 걸리면 불리지 않는다)
        lenient().when(timetableSyncService.canSyncStage(eq(100L), any(), any())).thenReturn(true);

        ArtistFestivalService.BatchUpdateResult result = updateSingle(af, new LineupUpdate(null, DAY2, DAY2));

        assertThat(result.errors()).isEqualTo(1);
        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY2);
    }

    @Test
    void 라인업_일괄수정_대표_아티스트로도_나오는_날짜는_크루_공연이_있어도_옮긴다() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1);
        given(timetableRepository.findByFestivalIdWithStage(100L)).willReturn(List.of(
                crewEntry("크루", "메인", DAY1, "아이유"), timetableEntry("아이유", "서브", DAY1)));
        allowAllStages();

        ArtistFestivalService.BatchUpdateResult result = updateSingle(af, new LineupUpdate(null, DAY2, DAY1));

        assertThat(result.success()).isEqualTo(1);
        then(timetableSyncService).should().syncDays(100L, "아이유", List.of(new LineupDayChange(DAY1, DAY2, null)));
    }

    @Test
    void 라인업_일괄수정_같은_날짜가_두번이면_거부() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1);

        ArtistFestivalService.BatchUpdateResult result = updateSingle(af,
                new LineupUpdate("메인", DAY1, DAY1), new LineupUpdate("서브", DAY1));

        assertThat(result.errors()).isEqualTo(1);
        assertThat(af.getDays()).hasSize(1);
    }

    @Test
    void 라인업_일괄수정_날짜를_비우면_날짜_미정으로_스테이지만_유지() {
        ArtistFestival af = artistFestivalWithId(10L, "아이유", DAY1);
        allowAllStages();

        updateSingle(af, new LineupUpdate("메인", null, DAY1));

        assertThat(af.getPerformanceDates()).isEmpty();
        assertThat(af.getStageName()).isEqualTo("메인");
    }

    @Test
    void 라인업_일괄수정_findById_반복_없이_findAllById로_한번에_조회() {
        ArtistFestival af1 = artistFestivalWithId(10L, "아이유");
        ArtistFestival af2 = artistFestivalWithId(11L, "뉴진스");
        // updateArtistFestivalsBatch는 Map.keySet()(Set)을 그대로 넘기므로 List가 아닌 Set으로 매칭해야 함
        given(artistFestivalRepository.findAllById(Set.of(10L, 11L))).willReturn(List.of(af1, af2));
        allowAllStages();

        ArtistFestivalService.BatchUpdateResult result = service.updateArtistFestivalsBatch(100L, Map.of(
                10L, List.of(new LineupUpdate("메인스테이지", null)),
                11L, List.of(new LineupUpdate("서브스테이지", null))));

        assertThat(result.success()).isEqualTo(2);
        assertThat(result.errors()).isEqualTo(0);
        then(artistFestivalRepository).should().findAllById(Set.of(10L, 11L));
        then(artistFestivalRepository).should(never()).findById(any());
    }

    @Test
    void 라인업_일괄수정_미등록_스테이지_행은_건드리지_않고_에러로_집계() {
        // syncDays는 별도 빈의 @Transactional이라 미등록 스테이지명에 예외를 던지면 그 순간
        // 트랜잭션이 rollback-only가 되어 성공한 행까지 전부 롤백된다. 그래서 예외를 catch하는
        // 대신 canSyncStage로 미리 걸러, 실패 행은 엔티티를 수정조차 하지 않아야 한다.
        ArtistFestival ok = artistFestivalWithId(10L, "아이유");
        ArtistFestival unregistered = artistFestivalWithId(11L, "뉴진스");
        given(artistFestivalRepository.findAllById(Set.of(10L, 11L))).willReturn(List.of(ok, unregistered));
        given(timetableSyncService.canSyncStage(100L, "메인스테이지", null)).willReturn(true);
        given(timetableSyncService.canSyncStage(100L, "OCR자유문자열무대", null)).willReturn(false);

        ArtistFestivalService.BatchUpdateResult result = service.updateArtistFestivalsBatch(100L, Map.of(
                10L, List.of(new LineupUpdate("메인스테이지", null)),
                11L, List.of(new LineupUpdate("OCR자유문자열무대", null))));

        assertThat(result.success()).isEqualTo(1);
        assertThat(result.errors()).isEqualTo(1);
        assertThat(unregistered.getStageName()).isNull();
    }

    @Test
    void 라인업_일괄수정_다른_페스티벌_행은_에러로_집계() {
        ArtistFestival wrongFestivalAf =
                artistFestival(artist(1L, "아이유"), festival(200L, null));
        given(artistFestivalRepository.findAllById(Set.of(10L))).willReturn(List.of(wrongFestivalAf));

        ArtistFestivalService.BatchUpdateResult result = service.updateArtistFestivalsBatch(
                100L, Map.of(10L, List.of(new LineupUpdate("메인스테이지", null))));

        assertThat(result.success()).isEqualTo(0);
        assertThat(result.errors()).isEqualTo(1);
    }

    // ── syncFromTimetableEntry ────────────────────────────────────────────

    @Test
    void 타임테이블에서_동기화_아티스트명_공백이면_무시() {
        service.syncFromTimetableEntry(100L, " ", new LineupUpdate("스테이지", LocalDate.now()));

        then(artistFestivalRepository).shouldHaveNoInteractions();
    }

    @Test
    void 타임테이블에서_동기화_다른_날짜의_출연일은_유지하고_추가() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null), DAY1);
        given(artistFestivalRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(Optional.of(af));

        service.syncFromTimetableEntry(100L, "아이유", new LineupUpdate("메인스테이지", DAY2));

        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY2);
        assertThat(af.getDays().get(1).getStageName()).isEqualTo("메인스테이지");
    }

    @Test
    void 타임테이블에서_동기화_날짜를_옮기면_원래_출연일을_대체() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null), DAY1);
        given(artistFestivalRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(Optional.of(af));

        service.syncFromTimetableEntry(100L, "아이유", new LineupUpdate("메인스테이지", DAY2, DAY1));

        assertThat(af.getPerformanceDates()).containsExactly(DAY2);
    }

    @Test
    void 타임테이블에서_동기화_옮겨간_날짜가_이미_출연일이면_원래_날짜도_유지() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null), DAY1, DAY2);
        given(artistFestivalRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(Optional.of(af));

        service.syncFromTimetableEntry(100L, "아이유", new LineupUpdate("메인스테이지", DAY2, DAY1));

        assertThat(af.getPerformanceDates()).containsExactly(DAY1, DAY2);
    }

    // 회귀: 잘못 넣은 타임테이블을 올바른 날짜로 고쳐도 잘못된 날짜가 출연일로 남으면 안 된다
    @Test
    void 타임테이블에서_동기화_자동등록된_날짜는_이미_있는_날짜로_옮겨도_지워진다() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null), DAY3);
        given(artistFestivalRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(Optional.of(af));

        service.syncFromTimetableEntry(100L, "아이유", new LineupUpdate("메인", DAY1));
        service.syncFromTimetableEntry(100L, "아이유", new LineupUpdate("메인", DAY3, DAY1));

        assertThat(af.getPerformanceDates()).containsExactly(DAY3);
    }

    @Test
    void 공연이_없어진_날짜는_자동등록된_출연일만_지운다() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null), DAY1);
        af.registerDay(new LineupUpdate("메인", DAY1));
        af.registerDay(new LineupUpdate("메인", DAY2));
        given(artistFestivalRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(Optional.of(af));

        service.unregisterTimetableDay(100L, "아이유", DAY1);
        service.unregisterTimetableDay(100L, "아이유", DAY2);

        assertThat(af.getPerformanceDates()).containsExactly(DAY1);
    }

    @Test
    void 날짜_미정이던_아티스트에_날짜를_추가하면_지정해둔_스테이지를_이어받는다() {
        ArtistFestival af = ArtistFestival.builder().artist(artist(1L, "아이유")).festival(festival(100L, null))
                .stageName("메인").build();

        af.addMissingDays(List.of(DAY1, DAY2));

        assertThat(af.getDays()).extracting(ArtistFestivalDay::getStageName).containsExactly("메인", "메인");
    }

    @Test
    void 타임테이블에서_동기화_참여정보_없으면_무시() {
        given(artistFestivalRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(Optional.empty());

        service.syncFromTimetableEntry(100L, "아이유", new LineupUpdate("메인스테이지", LocalDate.now()));
        // 예외 없이 조용히 무시됨
    }

    // ── 기타 조회 위임 ─────────────────────────────────────────────────────

    @Test
    void 영문명_포함_목록_조회() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null));
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(100L)).willReturn(List.of(af));

        List<ArtistNameOption> result = service.getArtistFestivalsWithEnName(100L);

        assertThat(result.get(0).name()).isEqualTo("아이유");
        assertThat(result.get(0).nameEn()).isEqualTo("아이유_EN");
    }

    @Test
    void 아티스트별_참여이력_조회() {
        List<ArtistFestival> list = List.of(artistFestival(artist(1L, "아이유"), festival(100L, null)));
        given(artistFestivalRepository.findByArtistIdOrderByFestivalStartDateDesc(1L)).willReturn(list);

        assertThat(service.getAppearancesByArtistId(1L)).isEqualTo(list);
    }


    @Test
    void 아티스트_소속_여부_확인() {
        given(artistFestivalRepository.existsByIdAndArtistId(10L, 1L)).willReturn(true);

        assertThat(service.existsByIdAndArtistId(10L, 1L)).isTrue();
    }

    @Test
    void 참여정보_아티스트_불일치시_예외() {
        given(artistFestivalRepository.existsByIdAndArtistId(10L, 1L)).willReturn(false);

        assertThatThrownBy(() -> service.getArtistFestivalByIdAndArtistId(10L, 1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("해당 아티스트의 셋리스트가 아닙니다.");
    }

    @Test
    void 참여정보_아티스트_일치시_조회() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null));
        given(artistFestivalRepository.existsByIdAndArtistId(10L, 1L)).willReturn(true);
        given(artistFestivalRepository.findByIdWithFestival(10L)).willReturn(Optional.of(af));

        assertThat(service.getArtistFestivalByIdAndArtistId(10L, 1L)).isEqualTo(af);
    }

    // ── removeArtistFromFestival ──────────────────────────────────────────

    @Test
    void 참여정보_삭제_성공() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null));
        given(artistFestivalRepository.findById(10L)).willReturn(Optional.of(af));

        service.removeArtistFromFestival(100L, 10L);

        ArgumentCaptor<ArtistFestival> captor = ArgumentCaptor.forClass(ArtistFestival.class);
        then(artistFestivalRepository).should().delete(captor.capture());
        assertThat(captor.getValue()).isEqualTo(af);
    }

    // 회귀: 셋리스트가 남은 아티스트를 제외하면 FK 오류로 "오류가 발생했습니다"만 보였다
    @Test
    void 참여정보_삭제_셋리스트가_있으면_이유를_알리고_지우지_않는다() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(100L, null));
        given(artistFestivalRepository.findById(10L)).willReturn(Optional.of(af));
        given(artistFestivalSongRepository.existsByArtistFestivalId(10L)).willReturn(true);

        assertThatThrownBy(() -> service.removeArtistFromFestival(100L, 10L))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("셋리스트를 먼저 삭제해주세요");
        then(artistFestivalRepository).should(never()).delete(any());
    }

    @Test
    void 참여정보_삭제_다른_페스티벌이면_예외() {
        ArtistFestival af = artistFestival(artist(1L, "아이유"), festival(200L, null));
        given(artistFestivalRepository.findById(10L)).willReturn(Optional.of(af));

        assertThatThrownBy(() -> service.removeArtistFromFestival(100L, 10L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("잘못된 페스티벌입니다.");
        then(artistFestivalRepository).should(never()).delete(any());
    }
}
