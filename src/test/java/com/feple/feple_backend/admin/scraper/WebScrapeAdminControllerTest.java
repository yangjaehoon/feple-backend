package com.feple.feple_backend.admin.scraper;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.feple.feple_backend.admin.festival.FestivalEntryWarningService;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.festival.service.FestivalAdminService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class WebScrapeAdminControllerTest {

    @Mock WebScraperService webScraperService;
    @Mock FestivalAdminService festivalAdminService;
    @Mock FestivalEntryWarningService festivalEntryWarningService;
    @Mock AdminLogService adminLogService;

    @InjectMocks WebScrapeAdminController controller;

    MockMvc mockMvc;
    ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    // ── POST /admin/crawl/scrape ──────────────────────────────────────────────

    @Test
    void 스크래핑_URL_없으면_400_반환() throws Exception {
        mockMvc.perform(post("/admin/crawl/scrape")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 스크래핑_성공_결과_반환() throws Exception {
        ScrapedFestivalDto result = mock(ScrapedFestivalDto.class);
        given(webScraperService.scrape(anyString(), anyString())).willReturn(result);

        mockMvc.perform(post("/admin/crawl/scrape")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void 스크래핑_IllegalArgument_400_반환() throws Exception {
        given(webScraperService.scrape(anyString(), anyString()))
                .willThrow(new InvalidRequestException("허용되지 않는 URL"));

        mockMvc.perform(post("/admin/crawl/scrape")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://blocked.com\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 스크래핑_RuntimeException_500_반환() throws Exception {
        given(webScraperService.scrape(anyString(), anyString()))
                .willThrow(new RuntimeException("연결 실패"));

        mockMvc.perform(post("/admin/crawl/scrape")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isInternalServerError());
    }

    // ── POST /admin/crawl/scrape/apply ────────────────────────────────────────

    @Test
    void 스크래핑_결과_적용_제목없으면_400_반환() throws Exception {
        ScraperApplyRequestDto req = new ScraperApplyRequestDto(
                null, null, null, null, "2026-06-01", "2026-06-03", null, null, false);

        mockMvc.perform(post("/admin/crawl/scrape/apply")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 스크래핑_결과_적용_성공_festivalId_반환() throws Exception {
        given(festivalAdminService.createFestival(any())).willReturn(1L);

        mockMvc.perform(post("/admin/crawl/scrape/apply")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.festivalId").value(1));
    }

    // 일반 등록 화면과 같은 저장 전 확인 — 같은 페스티벌이 겹치는 기간에 있으면 등록하지 않고 내용을 돌려준다
    @Test
    void 스크래핑_결과_적용_확인할_내용이_있으면_등록하지_않고_돌려준다() throws Exception {
        given(festivalEntryWarningService.warningsFor(any(), isNull())).willReturn(List.of("같은 제목의 페스티벌이 있습니다"));

        mockMvc.perform(post("/admin/crawl/scrape/apply")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0]").value("같은 제목의 페스티벌이 있습니다"))
                .andExpect(jsonPath("$.festivalId").doesNotExist());

        verify(festivalAdminService, never()).createFestival(any());
    }

    @Test
    void 스크래핑_결과_적용_확인했으면_확인_없이_등록한다() throws Exception {
        given(festivalAdminService.createFestival(any())).willReturn(2L);

        mockMvc.perform(post("/admin/crawl/scrape/apply")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyRequest(true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.festivalId").value(2));

        verify(festivalEntryWarningService, never()).warningsFor(any(), any());
    }

    private static ScraperApplyRequestDto applyRequest(boolean confirmWarnings) {
        return new ScraperApplyRequestDto("테스트 페스티벌", null, null, null,
                "2026-06-01", "2026-06-03", null, null, confirmWarnings);
    }
}
