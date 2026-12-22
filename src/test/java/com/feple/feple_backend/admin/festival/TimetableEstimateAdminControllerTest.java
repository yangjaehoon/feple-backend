package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.feple.feple_backend.global.KoreaClock;
import com.feple.feple_backend.timetable.dto.EstimatedEndEntry;
import com.feple.feple_backend.timetable.service.TimetableService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class TimetableEstimateAdminControllerTest {

    @Mock TimetableService timetableService;

    MockMvc mockMvc;

    private final EstimatedEndEntry upcoming = entry(1L, LocalDate.of(2027, 1, 10));
    private final EstimatedEndEntry ended = entry(2L, LocalDate.of(2026, 8, 1));
    private final EstimatedEndEntry noEndDate = entry(3L, null);

    @BeforeEach
    void setUp() {
        KoreaClock clock = new KoreaClock(Clock.fixed(
                LocalDate.of(2026, 12, 23).atStartOfDay(KoreaClock.ZONE).toInstant(), ZoneId.of(KoreaClock.ZONE_ID)));
        mockMvc = MockMvcBuilders.standaloneSetup(new TimetableEstimateAdminController(timetableService, clock)).build();
        given(timetableService.getEstimatedEntries()).willReturn(List.of(upcoming, ended, noEndDate));
    }

    private static EstimatedEndEntry entry(Long festivalId, LocalDate festivalEndDate) {
        return new EstimatedEndEntry(festivalId, "페스티벌" + festivalId, festivalEndDate, LocalDate.of(2026, 8, 1),
                "메인", "아이유", LocalTime.of(19, 0), LocalTime.of(20, 0));
    }

    @Test
    void 기본은_끝나지_않은_페스티벌의_공연만_보여주고_끝난_건수를_알린다() throws Exception {
        MvcResult result = mockMvc.perform(get("/admin/timetable-estimates"))
                .andExpect(view().name("admin/festival/timetable-estimates"))
                .andExpect(model().attribute("endedCount", 1))
                .andExpect(model().attribute("pageParams", ""))
                .andReturn();

        assertThat(content(result)).containsExactly(upcoming, noEndDate);
    }

    @Test
    void 끝난_페스티벌도_보기를_고르면_모두_보여주고_페이지_링크에_남긴다() throws Exception {
        MvcResult result = mockMvc.perform(get("/admin/timetable-estimates").param("includeEnded", "true"))
                .andExpect(model().attribute("pageParams", "includeEnded=true"))
                .andReturn();

        assertThat(content(result)).containsExactly(upcoming, ended, noEndDate);
    }

    @SuppressWarnings("unchecked")
    private static List<EstimatedEndEntry> content(MvcResult result) {
        return ((Page<EstimatedEndEntry>) Objects.requireNonNull(result.getModelAndView())
                .getModel().get("estimatesPage")).getContent();
    }
}
