package com.feple.feple_backend.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.repository.StageRepository;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TimetableSyncServiceTest {

    @Mock TimetableRepository timetableRepository;
    @Mock StageRepository stageRepository;

    @InjectMocks TimetableSyncService service;

    // ── syncDays ─────────────────────────────────────────────────────────

    private static final LocalDate DAY1 = LocalDate.of(2026, 8, 1);
    private static final LocalDate DAY2 = LocalDate.of(2026, 8, 2);
    private static final LocalDate DAY3 = LocalDate.of(2026, 8, 3);

    private TimetableEntry entryOn(LocalDate date) {
        return TimetableEntry.builder().artistName("아이유").stageName("서브").festivalDate(date).build();
    }

    @Test
    void 날짜를_바꾸면_그_날짜의_항목만_옮긴다() {
        TimetableEntry moved = entryOn(DAY1);
        TimetableEntry untouched = entryOn(DAY2);
        given(timetableRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(List.of(moved, untouched));

        service.syncDays(100L, "아이유", List.of(new LineupDayChange(DAY1, DAY3, null)));

        assertThat(moved.getFestivalDate()).isEqualTo(DAY3);
        assertThat(moved.getStageName()).isEqualTo("서브");
        assertThat(untouched.getFestivalDate()).isEqualTo(DAY2);
    }

    @Test
    void 두_날짜를_맞바꿔도_공연이_한쪽으로_합쳐지지_않는다() {
        TimetableEntry first = entryOn(DAY1);
        TimetableEntry second = entryOn(DAY2);
        given(timetableRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(List.of(first, second));

        service.syncDays(100L, "아이유",
                List.of(new LineupDayChange(DAY1, DAY2, null), new LineupDayChange(DAY2, DAY1, null)));

        assertThat(first.getFestivalDate()).isEqualTo(DAY2);
        assertThat(second.getFestivalDate()).isEqualTo(DAY1);
    }

    @Test
    void 스테이지를_바꾸면_그_날짜의_항목만_바뀐다() {
        Stage newStage = mock(Stage.class);
        given(newStage.getName()).willReturn("메인");
        given(stageRepository.findByFestivalIdAndName(100L, "메인")).willReturn(Optional.of(newStage));
        TimetableEntry changed = entryOn(DAY1);
        TimetableEntry untouched = entryOn(DAY2);
        given(timetableRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(List.of(changed, untouched));

        service.syncDays(100L, "아이유", List.of(new LineupDayChange(DAY1, DAY1, "메인")));

        assertThat(changed.getStageName()).isEqualTo("메인");
        assertThat(untouched.getStageName()).isEqualTo("서브");
    }

    @Test
    void 해당_날짜에_항목이_없으면_스테이지도_조회하지_않는다() {
        given(timetableRepository.findByFestivalIdAndArtistName(100L, "아이유")).willReturn(List.of());

        service.syncDays(100L, "아이유", List.of(new LineupDayChange(DAY1, DAY1, "메인")));

        then(stageRepository).shouldHaveNoInteractions();
    }

    // ── syncArtistName ───────────────────────────────────────────────────

    @Test
    void 아티스트명_변경시_해당이름_항목_모두_동기화() {
        TimetableEntry entry = TimetableEntry.builder()
                .artistName("이전이름").festivalDate(LocalDate.of(2026, 8, 1)).build();
        given(timetableRepository.findByFestivalIdAndArtistName(100L, "이전이름")).willReturn(List.of(entry));

        service.syncArtistName(100L, "이전이름", "새이름");

        assertThat(entry.getArtistName()).isEqualTo("새이름");
    }

    @Test
    void 이전_이름이_없으면_동기화_안함() {
        service.syncArtistName(100L, null, "새이름");

        then(timetableRepository).shouldHaveNoInteractions();
    }

    @Test
    void 이름이_기존값과_같으면_동기화_안함() {
        service.syncArtistName(100L, "동일이름", "동일이름");

        then(timetableRepository).shouldHaveNoInteractions();
    }
}
