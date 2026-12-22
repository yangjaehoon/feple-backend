package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewStatus;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FestivalChecklistItemTest {

    private static FestivalDetailDto detail(FestivalResponseDto festival, List<ArtistFestivalResponseDto> lineup) {
        return new FestivalDetailDto(festival, lineup, lineup, List.of(), Map.of(), List.of(), List.of(), null,
                List.of(), null, Map.of(), null, null, List.of());
    }

    @Test
    void 비어_있는_정보와_채운_정보를_구분하고_검수는_완료일_때만_채운_것으로_본다() {
        FestivalResponseDto festival = FestivalResponseDto.builder().id(1L).title("A").location("인천")
                .startDate(LocalDate.of(2027, 8, 1)).posterUrl("https://img.example/p.jpg").build();

        List<FestivalChecklistItem> items = FestivalChecklistItem.of(
                detail(festival, List.of(ArtistFestivalResponseDto.builder().artistId(1L).build())),
                new AdminReviewDto(AdminReviewStatus.NEEDS_REVIEW, null, null), AdminReviewDto.EMPTY);

        assertThat(items).extracting(FestivalChecklistItem::label, FestivalChecklistItem::done).containsExactly(
                tuple("포스터", true),
                tuple("기간·장소", true),
                tuple("좌표", false),
                tuple("라인업", true),
                tuple("타임테이블", false),
                tuple("예매 링크", false),
                tuple("부스", false),
                tuple("페스티벌 정보 검수", false),
                tuple("라인업 검수", false));
        assertThat(items.get(3).detail()).isEqualTo("1팀");
        assertThat(items.get(8).detail()).isEqualTo("표시 없음");
    }
}
