package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.festival.dto.FestivalRequestDto;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalEntryWarningServiceTest {

    @Mock FestivalRepository festivalRepository;
    @InjectMocks FestivalEntryWarningService service;

    @BeforeEach
    void setUp() {
        lenient().when(festivalRepository.findActiveOverlapping(any(), any())).thenReturn(List.of());
    }

    private static FestivalRequestDto dto(String title, String start, String end) {
        return FestivalRequestDto.builder().title(title)
                .startDate(LocalDate.parse(start)).endDate(LocalDate.parse(end)).build();
    }

    private static Festival festival(long id, String title, String start, String end) {
        return Festival.builder().id(id).title(title)
                .startDate(LocalDate.parse(start)).endDate(LocalDate.parse(end)).build();
    }

    @Test
    void 기간이_10일을_넘으면_일수와_날짜를_알린다() {
        assertThat(service.warningsFor(dto("한요한 언플러그드", "2026-02-22", "2026-03-22"), null))
                .singleElement().asString().contains("29일", "2026-02-22 ~ 2026-03-22");
        assertThat(service.warningsFor(dto("두 주말 페스티벌", "2026-08-01", "2026-08-10"), null)).isEmpty();
    }

    @Test
    void 제목이_같고_기간이_겹치는_페스티벌이_있으면_알린다() {
        given(festivalRepository.findActiveOverlapping(LocalDate.parse("2026-03-22"), LocalDate.parse("2026-03-22")))
                .willReturn(List.of(festival(5L, "한요한 언플러그드", "2026-03-22", "2026-03-22"),
                        festival(6L, "다른 공연", "2026-03-22", "2026-03-22")));

        List<String> warnings = service.warningsFor(dto("한요한  언플러그드!", "2026-03-22", "2026-03-22"), null);

        assertThat(warnings).singleElement().asString()
                .contains("같은 제목의 페스티벌", "'한요한 언플러그드' (2026-03-22 ~ 2026-03-22, ID 5)")
                .doesNotContain("다른 공연");
    }

    @Test
    void 수정할_때는_자기_자신을_중복으로_보지_않는다() {
        given(festivalRepository.findActiveOverlapping(any(), any()))
                .willReturn(List.of(festival(5L, "한요한 언플러그드", "2026-03-22", "2026-03-22")));

        assertThat(service.warningsFor(dto("한요한 언플러그드", "2026-03-22", "2026-03-22"), 5L)).isEmpty();
    }

    @Test
    void 날짜가_비었거나_거꾸로면_다른_검증에_맡기고_보지_않는다() {
        assertThat(service.warningsFor(FestivalRequestDto.builder().title("제목").build(), null)).isEmpty();
        assertThat(service.warningsFor(dto("제목", "2026-03-22", "2026-02-22"), null)).isEmpty();
        then(festivalRepository).should(never()).findActiveOverlapping(any(), any());
    }
}
