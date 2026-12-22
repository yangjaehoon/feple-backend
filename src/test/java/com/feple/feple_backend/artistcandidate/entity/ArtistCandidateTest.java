package com.feple.feple_backend.artistcandidate.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class ArtistCandidateTest {

    private static Festival festival(long id) {
        return Festival.builder().id(id).title("페스티벌" + id).build();
    }

    private static CandidateAppearance appearance(Festival festival, LocalDate date, LocalTime start) {
        return CandidateAppearance.builder().festival(festival).performanceDate(date).startTime(start).build();
    }

    @Test
    void 같은_페스티벌에_여러_날_나와도_출연_페스티벌은_1회로_센다() {
        ArtistCandidate candidate = ArtistCandidate.create("새밴드");
        candidate.addAppearance(appearance(festival(1), LocalDate.of(2026, 8, 7), LocalTime.of(19, 0)));
        candidate.addAppearance(appearance(festival(1), LocalDate.of(2026, 8, 8), LocalTime.of(19, 0)));
        candidate.addAppearance(appearance(festival(2), LocalDate.of(2026, 9, 1), null));

        assertThat(candidate.getFestivalCount()).isEqualTo(2);
        assertThat(candidate.getAppearanceCount()).isEqualTo(3);
        assertThat(candidate.getLatestPerformanceDate()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(candidate.isReadyToRegister()).isFalse();
    }

    @Test
    void 서로_다른_페스티벌_세_곳에_나오면_등록_대기다() {
        ArtistCandidate candidate = ArtistCandidate.create("새밴드");
        for (long id = 1; id <= ArtistCandidate.READY_FESTIVAL_COUNT; id++) {
            candidate.addAppearance(appearance(festival(id), null, null));
        }

        assertThat(candidate.isReadyToRegister()).isTrue();
        candidate.ignore();
        assertThat(candidate.isReadyToRegister()).isFalse();
    }

    @Test
    void 이름_영문명_별명을_대소문자와_띄어쓰기를_무시하고_비교한다() {
        ArtistCandidate candidate = ArtistCandidate.create("새 밴드");
        candidate.updateNames(new CandidateNames("새 밴드", "New Band", "뉴밴, NB"));

        assertThat(candidate.hasName("새밴드")).isTrue();
        assertThat(candidate.hasName("newband")).isTrue();
        assertThat(candidate.hasName("nb")).isTrue();
        assertThat(candidate.hasName("다른밴드")).isFalse();
        assertThat(candidate.hasName(" ")).isFalse();
    }

    @Test
    void 같은_페스티벌_날짜_시작_시간이면_같은_기록이다() {
        ArtistCandidate candidate = ArtistCandidate.create("새밴드");
        candidate.addAppearance(appearance(festival(1), null, null));

        assertThat(candidate.hasAppearance(new AppearanceSlot(1L, null, null))).isTrue();
        assertThat(candidate.hasAppearance(new AppearanceSlot(1L, LocalDate.of(2026, 8, 7), null))).isFalse();
    }

    @Test
    void 합치면_다른_후보의_이름은_별명으로_남고_없는_기록만_복사된다() {
        ArtistCandidate target = ArtistCandidate.create("새밴드");
        target.addAppearance(appearance(festival(1), LocalDate.of(2026, 8, 7), LocalTime.of(19, 0)));
        ArtistCandidate source = ArtistCandidate.create("New Band");
        source.addAppearance(appearance(festival(1), LocalDate.of(2026, 8, 7), LocalTime.of(19, 0)));
        source.addAppearance(appearance(festival(2), null, null));

        target.absorb(source);

        assertThat(target.getAliasList()).containsExactly("New Band");
        assertThat(target.getFestivalCount()).isEqualTo(2);
        assertThat(target.getAppearanceCount()).isEqualTo(2);
        assertThat(target.getAppearances()).allMatch(appearance -> appearance.getCandidate() == target);
    }

    @Test
    void 쉼표가_든_이름은_합쳐도_별명으로_넣지_않는다() {
        ArtistCandidate target = ArtistCandidate.create("어스윈드");
        target.absorb(ArtistCandidate.create("Earth, Wind & Fire"));

        assertThat(target.getAliasList()).isEmpty();
    }

    @Test
    void 이름을_바꾸면_유니크_키도_바뀐다() {
        ArtistCandidate candidate = ArtistCandidate.create("새 밴드");
        assertThat(candidate.getNameKey()).isEqualTo("새밴드");

        candidate.updateNames(new CandidateNames("New Band", null, null));

        assertThat(candidate.getNameKey()).isEqualTo("newband");
    }

    @Test
    void 등록된_후보는_제외하거나_합칠_수_없다() {
        ArtistCandidate registered = ArtistCandidate.create("새밴드");
        registered.markRegistered(10L);

        assertThat(registered.getRegisteredArtistId()).isEqualTo(10L);
        assertThatThrownBy(registered::ignore).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> ArtistCandidate.create("다른밴드").absorb(registered))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void 이름이_비었거나_너무_길면_만들지_않는다() {
        assertThatThrownBy(() -> ArtistCandidate.create("  ")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> ArtistCandidate.create("가".repeat(ArtistCandidate.NAME_MAX_LENGTH + 1)))
                .isInstanceOf(InvalidRequestException.class);
    }
}
