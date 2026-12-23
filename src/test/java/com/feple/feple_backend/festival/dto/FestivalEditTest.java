package com.feple.feple_backend.festival.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.global.MusicGenre;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FestivalEditTest {

    private static FestivalRequestDto current() {
        return FestivalRequestDto.builder()
                .title("지금 제목").description("지금 설명").location("지금 장소")
                .startDate(LocalDate.of(2026, 8, 1)).endDate(LocalDate.of(2026, 8, 2))
                .genres(List.of(MusicGenre.BAND)).build();
    }

    @Test
    void 보낸_칸만_현재_값에_덮어쓴다() {
        // 화면이 읽어 둔 옛 값(title 등)이 values에 남아 있어도, 보내지 않은 칸은 현재 값을 지킨다
        FestivalRequestDto sent = FestivalRequestDto.builder()
                .title("화면이 읽어 둔 옛 제목").description("새 설명").location("화면이 읽어 둔 옛 장소").build();

        FestivalRequestDto merged = new FestivalEdit(sent, Set.of("description")).applyTo(current());

        assertThat(merged.getDescription()).isEqualTo("새 설명");
        assertThat(merged.getTitle()).isEqualTo("지금 제목");
        assertThat(merged.getLocation()).isEqualTo("지금 장소");
        assertThat(merged.getGenres()).containsExactly(MusicGenre.BAND);
    }

    @Test
    void 포스터는_업로드_결과로만_바뀐다() {
        FestivalRequestDto sent = FestivalRequestDto.builder().posterKey("festivals/new.jpg").build();

        assertThat(new FestivalEdit(sent, Set.of()).applyTo(current()).getPosterKey()).isEqualTo("festivals/new.jpg");
    }
}
