package com.feple.feple_backend.artistcandidate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.artistcandidate.dto.AppearanceFields;
import com.feple.feple_backend.artistcandidate.dto.CandidateRecordOutcome;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import com.feple.feple_backend.artistcandidate.entity.CandidateNames;
import com.feple.feple_backend.artistcandidate.repository.ArtistCandidateRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CandidateAppearanceBatchTest {

    @Mock ArtistCandidateRepository repository;

    private final Festival festival = Festival.builder().id(7L).title("락페").build();
    private final Festival otherFestival = Festival.builder().id(8L).title("재즈페").build();

    private static AppearanceFields at(LocalTime start) {
        return new AppearanceFields(LocalDate.of(2026, 8, 7), "Main", start, start.plusMinutes(40), true, null);
    }

    private static ArtistCandidate candidate(String name, String nameEn, Festival festival) {
        ArtistCandidate candidate = ArtistCandidate.create(name);
        candidate.updateNames(new CandidateNames(name, nameEn, null));
        candidate.addAppearance(CandidateAppearance.builder().festival(festival).build());
        return candidate;
    }

    @Test
    void 처음_보는_이름은_upsert로_후보를_만들고_같은_입력의_다음_줄은_그_후보에_붙인다() {
        given(repository.findByNameKeyForUpdate("새밴드")).willReturn(Optional.of(ArtistCandidate.create("새밴드")));
        CandidateAppearanceBatch batch = new CandidateAppearanceBatch(repository, festival, List.of());

        CandidateRecordOutcome first = batch.record(" 새밴드 ", at(LocalTime.of(19, 0)));
        CandidateRecordOutcome second = batch.record("새 밴드", at(LocalTime.of(21, 0)));

        assertThat(first).isEqualTo(new CandidateRecordOutcome("새밴드", 1, true));
        assertThat(second).isEqualTo(new CandidateRecordOutcome("새밴드", 1, true));
        then(repository).should(times(1)).insertIfAbsent("새밴드", "새밴드");
        then(repository).should(never()).save(any());
    }

    @Test
    void 등록_완료된_후보와_이름이_같으면_기록을_쌓지_않는다() {
        ArtistCandidate registered = ArtistCandidate.create("새밴드");
        registered.markRegistered(10L);
        given(repository.findByNameKeyForUpdate("새밴드")).willReturn(Optional.of(registered));
        CandidateAppearanceBatch batch = new CandidateAppearanceBatch(repository, festival, List.of());

        assertThatThrownBy(() -> batch.record("새밴드", at(LocalTime.of(19, 0))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("이미 아티스트로 등록된 후보");
        assertThat(registered.getAppearanceCount()).isZero();
    }

    @Test
    void 영문명으로_적어도_기존_후보에_붙고_현재_페스티벌_수를_알려준다() {
        ArtistCandidate existing = candidate("새밴드", "New Band", otherFestival);
        CandidateAppearanceBatch batch = new CandidateAppearanceBatch(repository, festival, List.of(existing));

        CandidateRecordOutcome outcome = batch.record("newband", at(LocalTime.of(19, 0)));

        assertThat(outcome).isEqualTo(new CandidateRecordOutcome("새밴드", 2, true));
        assertThat(existing.getAppearanceCount()).isEqualTo(2);
        then(repository).should(never()).save(any());
    }

    @Test
    void 같은_기록을_다시_넣으면_건너뛴다() {
        ArtistCandidate existing = candidate("새밴드", null, otherFestival);
        CandidateAppearanceBatch batch = new CandidateAppearanceBatch(repository, festival, List.of(existing));

        batch.record("새밴드", at(LocalTime.of(19, 0)));
        CandidateRecordOutcome again = batch.record("새밴드", at(LocalTime.of(19, 0)));

        assertThat(again.added()).isFalse();
        assertThat(existing.getAppearanceCount()).isEqualTo(2);
    }

    @Test
    void 이름이_같은_후보가_여럿이면_저장하지_않는다() {
        CandidateAppearanceBatch batch = new CandidateAppearanceBatch(repository, festival, List.of(
                candidate("새밴드", null, otherFestival), candidate("다른밴드", "새밴드", otherFestival)));

        assertThatThrownBy(() -> batch.record("새밴드", at(LocalTime.of(19, 0))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("합친 뒤");
    }

    @Test
    void 결과_줄에_후보로_저장과_현재_횟수를_적는다() {
        assertThat(new CandidateRecordOutcome("새밴드", 3, true).toRow("입력", "2026-08-07").detail())
                .isEqualTo("후보로 저장: 새밴드 (현재 3회) · 2026-08-07");
    }
}
