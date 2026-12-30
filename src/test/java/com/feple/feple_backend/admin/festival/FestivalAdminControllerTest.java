package com.feple.feple_backend.admin.festival;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.feple.feple_backend.admin.checklist.FestivalChecklistService;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.support.AdminFormBinder;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.booth.entity.BoothType;
import com.feple.feple_backend.festival.dto.FestivalEdit;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import com.feple.feple_backend.festival.service.FestivalAdminService;
import com.feple.feple_backend.festival.suggestion.service.FestivalSuggestionAdminService;
import com.feple.feple_backend.global.MusicGenre;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.global.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

@ExtendWith(MockitoExtension.class)
class FestivalAdminControllerTest {

    @Mock FestivalAdminService festivalService;
    @Mock ArtistAdminService artistService;
    @Mock ArtistFestivalService artistFestivalService;
    @Mock FestivalDetailAggregationService festivalDetailAggregationService;
    @Mock FestivalChecklistService festivalChecklistService;
    @Mock FestivalSuggestionAdminService festivalSuggestionAdminService;
    @Mock AdminReviewService adminReviewService;
    @Mock FestivalCompletenessService festivalCompletenessService;
    @Mock AdminLogService adminLogService;
    @Mock FestivalEntryWarningService festivalEntryWarningService;

    FestivalAdminController controller;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        controller = new FestivalAdminController(festivalService, artistService, artistFestivalService,
                festivalDetailAggregationService, festivalChecklistService, festivalCompletenessService,
                festivalSuggestionAdminService,
                adminReviewService, adminLogService, new KakaoMapsProperties(""), adminFormBinder(),
                festivalEntryWarningService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        // 검수 정보가 없으면 서비스는 null이 아니라 EMPTY를 돌려준다(상세의 완성도 체크리스트가 쓴다)
        lenient().when(adminReviewService.getReview(any(), anyLong())).thenReturn(AdminReviewDto.EMPTY);
    }

    // 운영과 같은 변환(@DateTimeFormat)·검증(@NotBlank 등)으로 보낸 칸만 바인딩한다
    private static AdminFormBinder adminFormBinder() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        return new AdminFormBinder(new DefaultFormattingConversionService(), validator);
    }

    // ── GET /admin/festivals/new ──────────────────────────────────────────────

    @Test
    void 신규_페스티벌_폼_조회() throws Exception {
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());

        mockMvc.perform(get("/admin/festivals/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/create"))
                .andExpect(model().attributeExists("festival", "allArtists", "allRegions",
                        "allGenres", "allAgeRestrictions"));
    }

    @Test
    void 신규_페스티벌_폼_조회시_suggestionId와_이름_모델에_반영() throws Exception {
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());

        mockMvc.perform(get("/admin/festivals/new")
                        .param("name", "신청된 페스티벌")
                        .param("suggestionId", "7"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("suggestionId", 7L));
    }

    // ── GET /admin/festivals ──────────────────────────────────────────────────

    @Test
    void 목록_조회_뷰와_모델_속성_확인() throws Exception {
        given(festivalService.getFestivalsAdminPage(anyString(), anyInt(), anyInt()))
                .willReturn(new PageImpl<>(List.of()));
        given(festivalService.getEveryFestivalForAdmin()).willReturn(List.of());
        given(festivalChecklistService.getChecklistMap()).willReturn(Map.of());

        mockMvc.perform(get("/admin/festivals"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/list"))
                .andExpect(model().attributeExists("festivalsPage", "festivals", "keyword",
                        "checklistMap", "activeFestivalCount"));
    }

    @Test
    void 목록_탭에서_페이지를_넘겨도_목록_탭이_유지된다() throws Exception {
        given(festivalService.getFestivalsAdminPage(anyString(), anyInt(), anyInt()))
                .willReturn(new PageImpl<>(List.of()));
        given(festivalService.getEveryFestivalForAdmin()).willReturn(List.of());
        given(festivalChecklistService.getChecklistMap()).willReturn(Map.of());

        mockMvc.perform(get("/admin/festivals").param("page", "1").param("tab", "list"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("activeTab", "list"));
    }

    @Test
    void 빠진_정보와_진행_상태로_거르면_목록_탭에서_조건에_맞는_페스티벌만_보여준다() throws Exception {
        FestivalResponseDto noTimetable = FestivalResponseDto.builder().id(1L).title("A 페스티벌")
                .startDate(LocalDate.of(2027, 5, 1)).upcoming(true).build();
        FestivalResponseDto complete = FestivalResponseDto.builder().id(2L).title("B 페스티벌")
                .startDate(LocalDate.of(2027, 6, 1)).upcoming(true).build();
        FestivalResponseDto endedWithout = FestivalResponseDto.builder().id(3L).title("C 페스티벌")
                .startDate(LocalDate.of(2025, 6, 1)).ended(true).build();
        given(festivalService.getEveryFestivalForAdmin()).willReturn(List.of(noTimetable, complete, endedWithout));
        given(festivalCompletenessService.of(List.of(noTimetable, complete, endedWithout))).willReturn(Map.of(
                1L, new FestivalCompleteness(Set.of(FestivalGap.NO_TIMETABLE)),
                2L, new FestivalCompleteness(Set.of()),
                3L, new FestivalCompleteness(Set.of(FestivalGap.NO_TIMETABLE))));
        given(festivalChecklistService.getChecklistMap()).willReturn(Map.of());

        MvcResult result = mockMvc.perform(get("/admin/festivals")
                        .param("phase", "UPCOMING").param("gap", "NO_TIMETABLE"))
                .andExpect(model().attribute("activeTab", "list"))
                .andReturn();

        @SuppressWarnings("unchecked")
        Page<FestivalResponseDto> page = (Page<FestivalResponseDto>) Objects.requireNonNull(result.getModelAndView()).getModel().get("festivalsPage");
        assertThat(page.getContent()).containsExactly(noTimetable);
        then(festivalService).should(never()).getFestivalsAdminPage(anyString(), anyInt(), anyInt());
    }

    // ── GET /admin/festivals/{id} ─────────────────────────────────────────────

    @Test
    void 상세_조회_성공() throws Exception {
        FestivalDetailDto detail = new FestivalDetailDto(
                mock(FestivalResponseDto.class), List.of(), List.of(), List.of(),
                Map.of(), List.of(), List.of(), BoothType.values(), List.of(),
                "google-key", Map.of(), "", FestivalRatingStatsDto.EMPTY, List.of());
        given(festivalDetailAggregationService.getDetail(1L)).willReturn(detail);

        mockMvc.perform(get("/admin/festivals/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/detail"))
                .andExpect(model().attributeExists("festival", "participatingArtists",
                        "timetableEntries", "stages", "booths", "ticketLinks"));
    }

    @Test
    void 상세_조회는_알려진_섹션만_한_섹션_보기로_받는다() throws Exception {
        FestivalDetailDto detail = new FestivalDetailDto(
                mock(FestivalResponseDto.class), List.of(), List.of(), List.of(),
                Map.of(), List.of(), List.of(), BoothType.values(), List.of(),
                "google-key", Map.of(), "", FestivalRatingStatsDto.EMPTY, List.of());
        given(festivalDetailAggregationService.getDetail(1L)).willReturn(detail);

        mockMvc.perform(get("/admin/festivals/1").param("section", "timetable"))
                .andExpect(model().attribute("section", "timetable"));
        mockMvc.perform(get("/admin/festivals/1").param("section", "unknown"))
                .andExpect(model().attribute("section", (Object) null));
    }

    @Test
    void 상세_조회_예외_목록으로_리다이렉트() throws Exception {
        given(festivalDetailAggregationService.getDetail(99L))
                .willThrow(new ResourceNotFoundException("없는 페스티벌"));

        mockMvc.perform(get("/admin/festivals/99"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/festivals"))
                .andExpect(flash().attribute("errorMessage", "없는 페스티벌"));
    }

    @Test
    void 상세_조회_일반_예외_일반_에러메시지() throws Exception {
        given(festivalDetailAggregationService.getDetail(1L))
                .willThrow(new RuntimeException("DB 오류"));

        mockMvc.perform(get("/admin/festivals/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/festivals"))
                .andExpect(flash().attribute("errorMessage", "페스티벌 정보를 불러오는 중 오류가 발생했습니다."));
    }

    // ── GET /admin/festivals/{id}/edit ────────────────────────────────────────

    @Test
    void 편집_폼_조회_성공() throws Exception {
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festival.getPosterUrl()).willReturn("poster.jpg");
        given(festivalService.getFestival(1L)).willReturn(festival);
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());

        mockMvc.perform(get("/admin/festivals/1/edit"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/edit"))
                .andExpect(model().attributeExists("festivalId", "festival", "currentPosterUrl"))
                // 수정 폼은 이 칸들 중 바뀐 것만 보낸다(admin-partial-submit.js) — 서버가 받는 칸과 같아야 한다
                .andExpect(model().attribute("partialFields",
                        "ageRestriction,description,endDate,genres,latitude,location,longitude,region,startDate,title,titleEn"))
                .andExpect(model().attribute("resendFields", ""));
    }

    @Test
    void 편집_폼_조회_예외_목록으로_리다이렉트() throws Exception {
        given(festivalService.getFestival(99L))
                .willThrow(new ResourceNotFoundException("없는 페스티벌"));

        mockMvc.perform(get("/admin/festivals/99/edit"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/festivals"))
                .andExpect(flash().attribute("errorMessage", "없는 페스티벌"));
    }

    // ── POST /admin/festivals/{id}/delete ─────────────────────────────────────

    @Test
    void 페스티벌_삭제_성공_successMessage_설정() throws Exception {
        mockMvc.perform(post("/admin/festivals/1/delete"))
                .andExpect(redirectedUrl("/admin/festivals"))
                .andExpect(flash().attribute("successMessage", "페스티벌이 삭제되었습니다."));

        then(festivalService).should().deleteFestival(1L);
    }

    @Test
    void 페스티벌_삭제_실패_errorMessage_설정() throws Exception {
        willThrow(new RuntimeException("삭제 실패")).given(festivalService).deleteFestival(anyLong());

        mockMvc.perform(post("/admin/festivals/1/delete"))
                .andExpect(flash().attribute("errorMessage", "삭제 중 오류가 발생했습니다."));
    }

    // ── GET /admin/festivals/deleted ────────────────────────────────────────

    @Test
    void 삭제된_페스티벌_목록_조회() throws Exception {
        given(festivalService.getDeletedFestivals()).willReturn(List.of());

        mockMvc.perform(get("/admin/festivals/deleted"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/deleted"))
                .andExpect(model().attributeExists("festivals"));
    }

    // ── POST /admin/festivals/{id}/restore ──────────────────────────────────

    @Test
    void 페스티벌_복구_성공() throws Exception {
        mockMvc.perform(post("/admin/festivals/1/restore"))
                .andExpect(redirectedUrl("/admin/festivals/deleted"))
                .andExpect(flash().attribute("successMessage", "페스티벌이 복구되었습니다."));

        then(festivalService).should().restoreFestival(1L);
    }

    // ── POST /admin/festivals/new ─────────────────────────────────────────────

    @Test
    void 페스티벌_생성_중_예기치못한_예외_생성폼_에러로_렌더링() throws Exception {
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());
        willThrow(new RuntimeException("DB 오류")).given(festivalService).createFestival(any());

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/create"))
                .andExpect(model().attributeExists("errors"));
    }

    @Test
    void 페스티벌_생성_성공시_아티스트_연결후_상세로_리다이렉트() throws Exception {
        given(festivalService.createFestival(any())).willReturn(10L);

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL")
                        .param("artistIds", "1", "2"))
                .andExpect(redirectedUrl("/admin/festivals/10"))
                .andExpect(flash().attribute("successMessage", "'테스트 페스티벌' 페스티벌이 등록되었습니다."));

        then(artistFestivalService).should().linkArtistsToFestival(eq(10L), eq(List.of(1L, 2L)));
        then(adminLogService).should().log(any(), eq("FESTIVAL"), eq(10L), eq("테스트 페스티벌"));
    }

    @Test
    void 페스티벌_생성시_확인할_내용이_있으면_저장하지_않고_경고와_함께_폼을_다시_보여준다() throws Exception {
        given(festivalEntryWarningService.warningsFor(any(), isNull())).willReturn(List.of("기간이 29일입니다"));

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "한요한 언플러그드")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-02-22")
                        .param("endDate", "2026-03-22"))
                .andExpect(view().name("admin/festival/create"))
                .andExpect(model().attribute("entryWarnings", List.of("기간이 29일입니다")));

        then(festivalService).should(never()).createFestival(any());
        then(festivalService).should(never()).uploadPosterFile(any(), any());
    }

    @Test
    void 페스티벌_생성시_경고를_확인했다고_표시하면_저장한다() throws Exception {
        given(festivalService.createFestival(any())).willReturn(10L);

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "한요한 언플러그드")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-02-22")
                        .param("endDate", "2026-03-22")
                        .param("confirmWarnings", "true"))
                .andExpect(redirectedUrl("/admin/festivals/10"));

        then(festivalEntryWarningService).should(never()).warningsFor(any(), any());
    }

    @Test
    void 페스티벌_생성시_suggestionId_있으면_해당_신청_자동_승인() throws Exception {
        given(festivalService.createFestival(any())).willReturn(10L);

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL")
                        .param("suggestionId", "7"))
                .andExpect(status().is3xxRedirection());

        then(festivalSuggestionAdminService).should().approve(7L, 10L);
    }

    @Test
    void 페스티벌_생성시_신청_자동_승인_실패해도_등록_자체는_성공() throws Exception {
        given(festivalService.createFestival(any())).willReturn(10L);
        willThrow(new InvalidRequestException("이미 처리된 페스티벌 신청입니다."))
                .given(festivalSuggestionAdminService).approve(anyLong(), anyLong());

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL")
                        .param("suggestionId", "7"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/festivals/10"))
                .andExpect(flash().attribute("successMessage", "'테스트 페스티벌' 페스티벌이 등록되었습니다."));
    }

    @Test
    void 페스티벌_생성은_성공했지만_아티스트_연결_실패시_경고메시지() throws Exception {
        given(festivalService.createFestival(any())).willReturn(10L);
        willThrow(new RuntimeException("연결 실패")).given(artistFestivalService)
                .linkArtistsToFestival(anyLong(), any());

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(redirectedUrl("/admin/festivals/10"))
                .andExpect(flash().attribute("warningMessage",
                        "페스티벌은 등록되었으나 일부 아티스트 연결에 실패했습니다. 상세 탭에서 수동으로 추가해주세요."));
    }

    @Test
    void 페스티벌_생성시_종료일이_시작일보다_이전이면_생성폼_에러로_렌더링() throws Exception {
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());
        willThrow(new InvalidRequestException("종료일은 시작일보다 이전일 수 없습니다."))
                .given(festivalService).createFestival(any());

        mockMvc.perform(post("/admin/festivals/new")
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-05")
                        .param("endDate", "2026-08-01")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/create"))
                .andExpect(model().attributeExists("errors"));
    }

    @Test
    void 페스티벌_생성시_포스터_업로드_유효성오류면_생성폼_에러로_렌더링() throws Exception {
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());
        given(festivalService.uploadPosterFile(any(), any()))
                .willThrow(new InvalidRequestException("이미지 형식이 아닙니다."));

        mockMvc.perform(multipart("/admin/festivals/new")
                        .file("posterFile", new byte[]{1, 2, 3})
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/create"))
                .andExpect(model().attributeExists("errors"));

        then(festivalService).should(never()).createFestival(any());
    }

    @Test
    void 페스티벌_생성시_포스터_업로드_중_예기치못한_오류면_생성폼_에러로_렌더링() throws Exception {
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());
        given(festivalService.uploadPosterFile(any(), any()))
                .willThrow(new RuntimeException("S3 오류"));

        mockMvc.perform(multipart("/admin/festivals/new")
                        .file("posterFile", new byte[]{1, 2, 3})
                        .param("title", "테스트 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/create"))
                .andExpect(model().attributeExists("errors"));
    }

    // ── POST /admin/festivals/{id}/edit ───────────────────────────────────────

    @Test
    void 페스티벌_수정_성공() throws Exception {
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festival.getPosterUrl()).willReturn("poster.jpg");
        given(festivalService.getFestival(1L)).willReturn(festival);

        mockMvc.perform(post("/admin/festivals/1/edit")
                        .param("title", "수정된 페스티벌")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(redirectedUrl("/admin/festivals/1"))
                .andExpect(flash().attribute("successMessage", "페스티벌이 수정되었습니다."));

        then(festivalService).should().updateFestival(eq(1L), any());
    }

    private static FestivalResponseDto savedFestival() {
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festival.getTitle()).willReturn("원래 제목");
        given(festival.getDescription()).willReturn("원래 설명");
        given(festival.getLocation()).willReturn("잠실종합운동장");
        given(festival.getStartDate()).willReturn(LocalDate.of(2026, 8, 1));
        given(festival.getEndDate()).willReturn(LocalDate.of(2026, 8, 2));
        given(festival.getGenres()).willReturn(List.of(MusicGenre.BAND));
        return festival;
    }

    @Test
    void 페스티벌_수정은_보낸_칸만_서비스에_넘긴다() throws Exception {
        // 다른 목의 stubbing 도중에 savedFestival()의 stubbing을 시작하면 Mockito가 거부하므로 먼저 만든다
        FestivalResponseDto saved = savedFestival();
        given(festivalService.getFestival(1L)).willReturn(saved);

        mockMvc.perform(post("/admin/festivals/1/edit").param("description", "설명 한 줄만 수정"))
                .andExpect(redirectedUrl("/admin/festivals/1"))
                .andExpect(flash().attribute("successMessage", "페스티벌이 수정되었습니다."));

        ArgumentCaptor<FestivalEdit> sent = ArgumentCaptor.forClass(FestivalEdit.class);
        then(festivalService).should().updateFestival(eq(1L), sent.capture());
        assertThat(sent.getValue().sentFields()).containsExactly("description");
        assertThat(sent.getValue().values().getDescription()).isEqualTo("설명 한 줄만 수정");
    }

    @Test
    void 페스티벌_수정시_제목이나_날짜를_보내지_않으면_저장_전_확인을_하지_않는다() throws Exception {
        FestivalResponseDto saved = savedFestival();
        given(festivalService.getFestival(1L)).willReturn(saved);

        mockMvc.perform(post("/admin/festivals/1/edit").param("description", "설명만"))
                .andExpect(redirectedUrl("/admin/festivals/1"));

        then(festivalEntryWarningService).should(never()).warningsFor(any(), any());
    }

    @Test
    void 페스티벌_수정시_날짜를_보내면_자기_자신을_빼고_확인하고_경고가_있으면_저장하지_않는다() throws Exception {
        FestivalResponseDto saved = savedFestival();
        given(festivalService.getFestival(1L)).willReturn(saved);
        given(festivalEntryWarningService.warningsFor(any(), eq(1L))).willReturn(List.of("기간이 31일입니다"));

        mockMvc.perform(post("/admin/festivals/1/edit").param("endDate", "2026-08-31"))
                .andExpect(view().name("admin/festival/edit"))
                .andExpect(model().attribute("entryWarnings", List.of("기간이 31일입니다")))
                // 다시 보낼 때도 고친 종료일이 빠지지 않게 한다
                .andExpect(model().attribute("resendFields", "endDate"));

        then(festivalService).should(never()).updateFestival(anyLong(), any());

        mockMvc.perform(post("/admin/festivals/1/edit").param("endDate", "2026-08-31").param("confirmWarnings", "true"))
                .andExpect(redirectedUrl("/admin/festivals/1"));
        then(festivalService).should().updateFestival(eq(1L), any());
    }

    @Test
    void 페스티벌_수정시_장르를_모두_끄면_표시값으로_비운다() throws Exception {
        // 다른 목의 stubbing 도중에 savedFestival()의 stubbing을 시작하면 Mockito가 거부하므로 먼저 만든다
        FestivalResponseDto saved = savedFestival();
        given(festivalService.getFestival(1L)).willReturn(saved);

        mockMvc.perform(post("/admin/festivals/1/edit").param("_genres", "on"))
                .andExpect(redirectedUrl("/admin/festivals/1"));

        ArgumentCaptor<FestivalEdit> sent = ArgumentCaptor.forClass(FestivalEdit.class);
        then(festivalService).should().updateFestival(eq(1L), sent.capture());
        assertThat(sent.getValue().sentFields()).containsExactly("genres");
        assertThat(sent.getValue().values().getGenres()).isEmpty();
    }

    @Test
    void 페스티벌_수정은_폼에_없는_포스터_키를_요청으로_바꾸지_않는다() throws Exception {
        // 다른 목의 stubbing 도중에 savedFestival()의 stubbing을 시작하면 Mockito가 거부하므로 먼저 만든다
        FestivalResponseDto saved = savedFestival();
        given(festivalService.getFestival(1L)).willReturn(saved);

        mockMvc.perform(post("/admin/festivals/1/edit").param("posterKey", "festivals/other.jpg"))
                .andExpect(redirectedUrl("/admin/festivals/1"));

        ArgumentCaptor<FestivalEdit> sent = ArgumentCaptor.forClass(FestivalEdit.class);
        then(festivalService).should().updateFestival(eq(1L), sent.capture());
        assertThat(sent.getValue().sentFields()).isEmpty();
        assertThat(sent.getValue().values().getPosterKey()).isNull();
    }

    @Test
    void 페스티벌_수정시_형식이_틀린_값은_예외_원문_없이_알려준다() throws Exception {
        // 다른 목의 stubbing 도중에 savedFestival()의 stubbing을 시작하면 Mockito가 거부하므로 먼저 만든다
        FestivalResponseDto saved = savedFestival();
        given(festivalService.getFestival(1L)).willReturn(saved);
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());

        mockMvc.perform(post("/admin/festivals/1/edit").param("region", "NOWHERE"))
                .andExpect(view().name("admin/festival/edit"))
                .andExpect(model().attribute("errors", List.of("'region' 칸의 형식이 올바르지 않습니다.")));

        then(festivalService).should(never()).updateFestival(any(), any());
    }

    @Test
    void 수정시_페스티벌_없으면_목록으로_리다이렉트() throws Exception {
        given(festivalService.getFestival(99L)).willThrow(new ResourceNotFoundException("없는 페스티벌"));

        mockMvc.perform(post("/admin/festivals/99/edit")
                        .param("title", "수정")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(redirectedUrl("/admin/festivals"))
                .andExpect(flash().attribute("errorMessage", "없는 페스티벌"));

        then(festivalService).should(never()).updateFestival(any(), any());
    }

    @Test
    void 수정시_유효성오류면_편집폼_에러로_렌더링() throws Exception {
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festival.getPosterUrl()).willReturn("poster.jpg");
        given(festivalService.getFestival(1L)).willReturn(festival);
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());

        mockMvc.perform(post("/admin/festivals/1/edit")
                        .param("title", "")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/edit"))
                .andExpect(model().attributeExists("errors", "currentPosterUrl"));

        then(festivalService).should(never()).updateFestival(any(), any());
    }

    @Test
    void 수정시_포스터가_없는_페스티벌도_유효성오류면_예외없이_편집폼_렌더링() throws Exception {
        // getPosterUrl()이 null(포스터 미등록)이어도 "페스티벌을 찾지 못함"과 혼동해 목록으로
        // 잘못 리다이렉트되거나 예외가 발생하면 안 된다.
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festivalService.getFestival(1L)).willReturn(festival);
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());

        mockMvc.perform(post("/admin/festivals/1/edit")
                        .param("title", "")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/edit"))
                .andExpect(model().attributeExists("errors"))
                .andExpect(model().attribute("currentPosterUrl", (Object) null));

        then(festivalService).should(never()).updateFestival(any(), any());
    }

    @Test
    void 수정시_종료일이_시작일보다_이전이면_편집폼_에러로_렌더링() throws Exception {
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festival.getPosterUrl()).willReturn("poster.jpg");
        given(festivalService.getFestival(1L)).willReturn(festival);
        given(artistService.getAllArtistsSortedByName()).willReturn(List.of());
        willThrow(new InvalidRequestException("종료일은 시작일보다 이전일 수 없습니다."))
                .given(festivalService).updateFestival(eq(1L), any());

        mockMvc.perform(post("/admin/festivals/1/edit")
                        .param("title", "수정")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-05")
                        .param("endDate", "2026-08-01")
                        .param("region", "SEOUL"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/festival/edit"))
                .andExpect(model().attributeExists("errors"))
                // 다시 그린 폼에서는 방금 보낸 칸이 화면의 처음 값이 되므로 다음 제출에도 꼭 보내게 한다
                .andExpect(model().attribute("resendFields", "description,endDate,location,region,startDate,title"));
    }

    @Test
    void 수정중_예기치못한_예외면_errorMessage_설정후_상세로_리다이렉트() throws Exception {
        FestivalResponseDto festival = mock(FestivalResponseDto.class);
        given(festival.getPosterUrl()).willReturn("poster.jpg");
        given(festivalService.getFestival(1L)).willReturn(festival);
        willThrow(new RuntimeException("DB 오류")).given(festivalService).updateFestival(eq(1L), any());

        mockMvc.perform(post("/admin/festivals/1/edit")
                        .param("title", "수정")
                        .param("description", "설명")
                        .param("location", "서울")
                        .param("startDate", "2026-08-01")
                        .param("endDate", "2026-08-02")
                        .param("region", "SEOUL"))
                .andExpect(redirectedUrl("/admin/festivals/1"))
                .andExpect(flash().attribute("errorMessage", "수정 중 오류가 발생했습니다."));
    }

    // ── POST /admin/festivals/{id}/restore (실패) ───────────────────────────

    @Test
    void 페스티벌_복구_실패시_에러메시지() throws Exception {
        willThrow(new RuntimeException("복구 실패")).given(festivalService).restoreFestival(anyLong());

        mockMvc.perform(post("/admin/festivals/1/restore"))
                .andExpect(redirectedUrl("/admin/festivals/deleted"))
                .andExpect(flash().attribute("errorMessage", "복구 중 오류가 발생했습니다."));
    }
}
