package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.checklist.FestivalChecklistService;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.AdminConstants;
import com.feple.feple_backend.admin.support.AdminFormBinder;
import com.feple.feple_backend.admin.support.AdminPages;
import com.feple.feple_backend.admin.support.BindingResultUtils;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.dto.FestivalEdit;
import com.feple.feple_backend.festival.dto.FestivalRequestDto;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import com.feple.feple_backend.festival.entity.AgeRestriction;
import com.feple.feple_backend.festival.entity.Region;
import com.feple.feple_backend.festival.service.FestivalAdminService;
import com.feple.feple_backend.festival.suggestion.service.FestivalSuggestionAdminService;
import com.feple.feple_backend.global.MusicGenre;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.global.exception.ResourceNotFoundException;
import com.feple.feple_backend.ticketlink.service.TicketLinkBulkService;
import com.feple.feple_backend.timetable.entity.PerformanceTime;
import com.feple.feple_backend.timetable.service.TimetableBulkService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.FESTIVALS)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/festivals")
public class FestivalAdminController {

    // 상세 화면을 한 섹션만 그릴 때 쓰는 이름(화면 안의 앵커 id와 같다) → 표시 이름. 순서대로 링크를 만든다.
    private static final Map<String, String> DETAIL_SECTIONS = detailSections();
    // 생성·수정 폼의 th:object 이름(create.html, edit.html)
    private static final String FESTIVAL_FORM = "festival";
    // 수정 폼(edit.html)의 칸. 포스터 키·아티스트 목록은 폼 칸이 아니라 요청으로 바꿀 수 없다
    private static final Set<String> EDITABLE_FIELDS = Set.of(
            "title", "titleEn", "description", "location", "startDate", "endDate",
            "genres", "region", "ageRestriction", "latitude", "longitude");

    // 수정 폼이 "바뀐 칸만 보내기"에 쓰는 칸 목록(admin-partial-submit.js) — 서버가 받는 칸과 같은 목록을 쓴다
    private static final String EDITABLE_FIELDS_ATTRIBUTE = String.join(",", new TreeSet<>(EDITABLE_FIELDS));
    // 저장 전 확인(FestivalEntryWarningService)을 받는 칸과, 확인했다는 표시의 요청 이름
    private static final Set<String> WARNING_CHECKED_FIELDS = Set.of("title", "startDate", "endDate");
    private static final String CONFIRM_WARNINGS = "confirmWarnings";

    private static Map<String, String> detailSections() {
        Map<String, String> sections = new LinkedHashMap<>();
        sections.put("info", "기본 정보");
        sections.put("review", "출처·검수");
        sections.put("artists", "참여 아티스트");
        sections.put("timetable", "타임테이블");
        sections.put("booths", "부스");
        sections.put("ticket-links", "예매 링크");
        sections.put("setlist", "셋리스트");
        return Collections.unmodifiableMap(sections);
    }


    private final FestivalAdminService festivalService;
    private final ArtistAdminService artistService;
    private final ArtistFestivalService artistFestivalService;
    private final FestivalDetailAggregationService festivalDetailAggregationService;
    private final FestivalChecklistService festivalChecklistService;
    private final FestivalCompletenessService festivalCompletenessService;
    private final FestivalSuggestionAdminService festivalSuggestionAdminService;
    private final AdminReviewService adminReviewService;
    private final AdminLogService adminLogService;
    private final KakaoMapsProperties kakaoMapsProperties;
    private final AdminFormBinder adminFormBinder;
    private final FestivalEntryWarningService festivalEntryWarningService;

    // 생성 폼도 포스터 키·아티스트 목록은 요청으로 받지 않는다(포스터는 업로드, 아티스트는 artistIds로만)
    @InitBinder(FESTIVAL_FORM)
    void restrictFestivalForm(WebDataBinder binder) {
        binder.setDisallowedFields("posterKey", "artists*");
    }

    @GetMapping("/new")
    public String showCreateForm(@RequestParam(required = false) String name,
                                 @RequestParam(required = false) Long suggestionId,
                                 Model model) {
        FestivalRequestDto dto = new FestivalRequestDto();
        if (name != null && !name.isBlank()) {
            dto.setTitle(name.trim());
        }
        model.addAttribute("festival", dto);
        model.addAttribute("suggestionId", suggestionId);
        populateFestivalFormModel(model);
        return "admin/festival/create";
    }

    @PostMapping("/new")
    public String createFestival(@Valid @ModelAttribute("festival") FestivalRequestDto dto,
                                 BindingResult bindingResult,
                                 @RequestParam(value = "posterFile", required = false) MultipartFile posterFile,
                                 @RequestParam(value = "artistIds", required = false) List<Long> artistIds,
                                 @RequestParam(required = false) Long suggestionId,
                                 @RequestParam(name = CONFIRM_WARNINGS, defaultValue = "false") boolean confirmWarnings,
                                 Model model,
                                 RedirectAttributes ra) {

        // 확인받을 내용이 있으면 포스터를 올리기 전에 폼을 다시 보여준다(되돌아갈 때 올린 파일이 버려지지 않게)
        if (!bindingResult.hasErrors() && needsConfirmation(dto, null, confirmWarnings, model)) {
            return renderCreateFormWithError(bindingResult, suggestionId, model);
        }

        applyPosterFile(posterFile, dto, bindingResult);

        if (bindingResult.hasErrors()) {
            return renderCreateFormWithError(bindingResult, suggestionId, model);
        }

        try {
            return createFestivalAndLinkArtists(dto, artistIds, suggestionId, ra);
        } catch (InvalidRequestException e) {
            rejectEndDateError(bindingResult, e);
            return renderCreateFormWithError(bindingResult, suggestionId, model);
        } catch (Exception e) {
            log.error("페스티벌 생성 실패. title={}", dto.getTitle(), e);
            bindingResult.reject("error.create", "생성 중 오류가 발생했습니다.");
            return renderCreateFormWithError(bindingResult, suggestionId, model);
        }
    }

    private String createFestivalAndLinkArtists(FestivalRequestDto dto, List<Long> artistIds, Long suggestionId, RedirectAttributes ra) {
        Long festivalId = festivalService.createFestival(dto);
        adminLogService.log(AdminAction.FESTIVAL_CREATE, "FESTIVAL", festivalId, dto.getTitle());
        resolveSourceSuggestion(suggestionId, festivalId);
        if (!linkArtists(festivalId, artistIds, ra)) {
            return "redirect:/admin/festivals/" + festivalId;
        }
        ra.addFlashAttribute("successMessage", "'" + dto.getTitle() + "' 페스티벌이 등록되었습니다.");
        return "redirect:/admin/festivals/" + festivalId;
    }

    // 페스티벌 신청 목록의 "페스티벌 등록" 링크로 이 폼에 들어온 경우, 생성 성공 시 해당 신청을
    // 자동으로 승인 처리한다 — 관리자가 승인 모달에 ID를 다시 입력하지 않아도 되게 하기 위함.
    // 페스티벌은 이미 생성됐으므로 해소 실패는 경고만 남기고 넘어간다.
    private void resolveSourceSuggestion(Long suggestionId, Long festivalId) {
        if (suggestionId == null) return;
        try {
            festivalSuggestionAdminService.approve(suggestionId, festivalId);
            adminLogService.log(AdminAction.FESTIVAL_SUGGESTION_APPROVE, "FESTIVAL_SUGGESTION", suggestionId, null);
        } catch (Exception e) {
            log.warn("페스티벌 신청 자동 승인 실패: suggestionId={}, festivalId={}", suggestionId, festivalId, e);
        }
    }

    /** 아티스트 연결 성공 여부를 반환한다. 실패해도 페스티벌 자체는 이미 생성된 상태이므로 경고만 남기고 계속 진행한다. */
    private boolean linkArtists(Long festivalId, List<Long> artistIds, RedirectAttributes ra) {
        try {
            artistFestivalService.linkArtistsToFestival(festivalId, artistIds);
            return true;
        } catch (Exception linkEx) {
            log.error("아티스트 연결 실패 festivalId={}", festivalId, linkEx);
            ra.addFlashAttribute("warningMessage", "페스티벌은 등록되었으나 일부 아티스트 연결에 실패했습니다. 상세 탭에서 수동으로 추가해주세요.");
            return false;
        }
    }

    /** 종료일 관련 IllegalArgumentException(생성/수정 공통)을 endDate 필드 에러로 노출한다. */
    private void rejectEndDateError(BindingResult bindingResult, IllegalArgumentException e) {
        bindingResult.rejectValue("endDate", "error.endDate", e.getMessage());
    }

    private String renderCreateFormWithError(BindingResult bindingResult, Long suggestionId, Model model) {
        model.addAttribute("errors", BindingResultUtils.extractErrorMessages(bindingResult));
        model.addAttribute("suggestionId", suggestionId);
        populateFestivalFormModel(model);
        return "admin/festival/create";
    }

    @GetMapping
    public String listFestivals(@ModelAttribute FestivalListParams params, Model model) {
        List<FestivalResponseDto> allFestivals = festivalService.getEveryFestivalForAdmin();
        Map<Long, FestivalCompleteness> completeness = festivalCompletenessService.of(allFestivals);
        Page<FestivalResponseDto> festivalsPage = params.hasFilter()
                ? filteredPage(allFestivals, completeness, params)
                : festivalService.getFestivalsAdminPage(params.keyword(), params.page(), AdminConstants.FESTIVAL_LIST_PAGE_SIZE);

        List<FestivalResponseDto> activeFestivals = allFestivals.stream().filter(festival -> !festival.isEnded()).toList();
        List<Long> activeFestivalIds = activeFestivals.stream().map(FestivalResponseDto::getId).toList();

        model.addAttribute("festivalsPage", festivalsPage);
        model.addAttribute("completenessMap", completeness);
        model.addAttribute("phaseCounts", countByPhase(allFestivals));
        model.addAttribute("allPhases", FestivalPhase.values());
        model.addAttribute("allFestivalGaps", FestivalGap.values());
        model.addAttribute("phase", params.phaseFilter());
        model.addAttribute("festivalGap", params.gapFilter());
        model.addAttribute("pageParams", params.pageParams());
        model.addAttribute("festivals", activeFestivals);
        model.addAttribute("keyword", params.keyword());
        model.addAttribute("activeTab", params.tab());
        model.addAttribute("checklistMap", festivalChecklistService.getChecklistMap());
        model.addAttribute("timetableAutoCompleteMap", artistFestivalService.computeTimetableCompleteMap(activeFestivalIds));
        model.addAttribute("activeFestivalCount", (long) activeFestivals.size());
        return "admin/festival/list";
    }

    // 진행 상태·빠진 정보 필터: 전체 페스티벌(관리자 목록은 수백 건 이하)을 걸러 DB 목록과 같은 순서(시작일 최신순)로 자른다
    private static Page<FestivalResponseDto> filteredPage(List<FestivalResponseDto> festivals,
                                                          Map<Long, FestivalCompleteness> completeness,
                                                          FestivalListParams params) {
        String keyword = params.keyword().strip().toLowerCase(Locale.ROOT);
        List<FestivalResponseDto> filtered = festivals.stream()
                .filter(festival -> keyword.isEmpty()
                        || (festival.getTitle() != null && festival.getTitle().toLowerCase(Locale.ROOT).contains(keyword)))
                .filter(festival -> params.phaseFilter() == null || params.phaseFilter().matches(festival))
                .filter(festival -> params.gapFilter() == null || completeness.get(festival.getId()).has(params.gapFilter()))
                .sorted(Comparator.comparing(FestivalResponseDto::getStartDate,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return AdminPages.slice(filtered, params.page(), AdminConstants.FESTIVAL_LIST_PAGE_SIZE);
    }

    // 목록 상단 탭의 "예정 N · 진행 중 N · 종료 N"
    private static Map<FestivalPhase, Long> countByPhase(List<FestivalResponseDto> festivals) {
        Map<FestivalPhase, Long> counts = new EnumMap<>(FestivalPhase.class);
        for (FestivalPhase phase : FestivalPhase.values()) {
            counts.put(phase, festivals.stream().filter(phase::matches).count());
        }
        return counts;
    }

    @GetMapping("/{id}/edit")
    public String showEditForm(@PathVariable Long id, Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> {
                    FestivalResponseDto festival = festivalService.getFestival(id);
                    model.addAttribute("festivalId", id);
                    model.addAttribute("festival", FestivalRequestDto.from(festival));
                    model.addAttribute("currentPosterUrl", festival.getPosterUrl());
                    addPartialSubmitModel(model, Set.of());
                    populateFestivalFormModel(model);
                },
                "admin/festival/edit",
                e -> log.error("페스티벌 편집 폼 조회 실패. id={}", id, e),
                "페스티벌 정보를 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/festivals",
                ra);
    }

    // 보낸 칸만 바꾼다: 현재 값으로 채운 폼 위에 요청을 덮어써서, 설명 한 줄만 보내도 나머지 칸은 그대로 남는다.
    // 포스터 파일 없이 일반 폼(application/x-www-form-urlencoded)으로 보내도 된다.
    @PostMapping("/{id}/edit")
    public String updateFestival(@PathVariable Long id,
                                 HttpServletRequest request,
                                 @RequestParam(value="posterFile", required=false) MultipartFile posterFile,
                                 Model model,
                                 RedirectAttributes ra
    ) {
        Optional<FestivalResponseDto> current = findFestivalForEdit(id, ra);
        if (current.isEmpty()) return "redirect:/admin/festivals";
        String currentPosterUrl = current.get().getPosterUrl();
        FestivalRequestDto dto = FestivalRequestDto.from(current.get());
        AdminFormBinder.BoundForm form = adminFormBinder.bindSentFields(dto, FESTIVAL_FORM, request, EDITABLE_FIELDS);
        BindingResult bindingResult = form.bindingResult();
        model.addAllAttributes(bindingResult.getModel());
        applyPosterFile(posterFile, dto, bindingResult);
        // 오류로 폼을 다시 그리면 방금 고친 값이 화면의 "처음 값"이 되므로, 보냈던 칸은 다음 제출에도 꼭 보내게 한다
        addPartialSubmitModel(model, form.sentFields());
        if (bindingResult.hasErrors()) {
            return renderEditFormWithError(bindingResult, id, currentPosterUrl, model);
        }
        if (sendsCheckedFields(form.sentFields())
                && needsConfirmation(dto, id, Boolean.parseBoolean(request.getParameter(CONFIRM_WARNINGS)), model)) {
            return renderEditFormWithError(bindingResult, id, currentPosterUrl, model);
        }
        try {
            festivalService.updateFestival(id, new FestivalEdit(dto, form.sentFields()));
            adminLogService.log(AdminAction.FESTIVAL_UPDATE, "FESTIVAL", id, dto.getTitle());
            ra.addFlashAttribute("successMessage", "페스티벌이 수정되었습니다.");
        } catch (InvalidRequestException e) {
            rejectEndDateError(bindingResult, e);
            return renderEditFormWithError(bindingResult, id, currentPosterUrl, model);
        } catch (Exception e) {
            log.error("페스티벌 수정 실패. id={}", id, e);
            ra.addFlashAttribute("errorMessage", AdminConstants.MSG_UPDATE_ERROR);
            return "redirect:/admin/festivals/" + id;
        }
        return "redirect:/admin/festivals/" + id;
    }

    /**
     * 기간이 지나치게 길거나 같은 제목의 페스티벌이 겹치는 기간에 있으면 확인받는다. 관리자가 "확인했다"를
     * 표시하고 다시 보내면 저장한다. 확인받아야 하면 경고를 모델에 넣고 true를 돌려준다.
     */
    private boolean needsConfirmation(FestivalRequestDto dto, Long excludeId, boolean confirmed, Model model) {
        if (confirmed) return false;
        List<String> warnings = festivalEntryWarningService.warningsFor(dto, excludeId);
        if (warnings.isEmpty()) return false;
        model.addAttribute("entryWarnings", warnings);
        return true;
    }

    // 수정은 보낸 칸만 바꾸므로, 확인할 칸(제목·날짜)을 보냈을 때만 확인받는다
    private static boolean sendsCheckedFields(Set<String> sentFields) {
        return WARNING_CHECKED_FIELDS.stream().anyMatch(sentFields::contains);
    }

    private Optional<FestivalResponseDto> findFestivalForEdit(Long id, RedirectAttributes ra) {
        try {
            return Optional.of(festivalService.getFestival(id));
        } catch (ResourceNotFoundException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return Optional.empty();
        }
    }

    private String renderEditFormWithError(BindingResult bindingResult, Long id, String currentPosterUrl, Model model) {
        model.addAttribute("errors", BindingResultUtils.extractErrorMessages(bindingResult));
        model.addAttribute("festivalId", id);
        model.addAttribute("currentPosterUrl", currentPosterUrl);
        populateFestivalFormModel(model);
        return "admin/festival/edit";
    }

    @PostMapping("/{id}/delete")
    public String deleteFestival(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    festivalService.deleteFestival(id);
                    adminLogService.log(AdminAction.FESTIVAL_DELETE, "FESTIVAL", id, null);
                },
                "페스티벌이 삭제되었습니다.",
                e -> log.error("페스티벌 삭제 실패. id={}", id, e),
                AdminConstants.MSG_DELETE_ERROR,
                ra);
        return "redirect:/admin/festivals";
    }

    @GetMapping("/deleted")
    public String deletedFestivals(Model model) {
        model.addAttribute("festivals", festivalService.getDeletedFestivals());
        return "admin/festival/deleted";
    }

    @PostMapping("/{id}/restore")
    public String restoreFestival(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    festivalService.restoreFestival(id);
                    adminLogService.log(AdminAction.FESTIVAL_RESTORE, "FESTIVAL", id, null);
                },
                "페스티벌이 복구되었습니다.",
                e -> log.error("페스티벌 복구 실패. id={}", id, e),
                AdminConstants.MSG_RESTORE_ERROR,
                ra);
        return "redirect:/admin/festivals/deleted";
    }

    private void applyPosterFile(MultipartFile posterFile, FestivalRequestDto dto,
                                  BindingResult bindingResult) {
        if (posterFile == null || posterFile.isEmpty()) return;
        try {
            dto.setPosterKey(festivalService.uploadPosterFile(posterFile, dto.getStartDate()));
        } catch (InvalidRequestException e) {
            if (bindingResult != null)
                bindingResult.rejectValue("posterKey", "upload.failed", e.getMessage());
        } catch (Exception e) {
            log.error("포스터 업로드 실패", e);
            if (bindingResult != null)
                bindingResult.rejectValue("posterKey", "upload.failed", "포스터 업로드 중 오류가 발생했습니다.");
        }
    }

    /**
     * 수정 폼은 처음 값과 달라진 칸만 보낸다(admin-partial-submit.js). 손대지 않은 칸(특히 긴 설명)을 다시 보내다
     * 내용이 바뀌는 사고를 막는다. resendFields는 바뀌지 않았어도 항상 보낼 칸이다.
     */
    private static void addPartialSubmitModel(Model model, Set<String> resendFields) {
        model.addAttribute("partialFields", EDITABLE_FIELDS_ATTRIBUTE);
        model.addAttribute("resendFields", String.join(",", new TreeSet<>(resendFields)));
    }

    private void populateFestivalFormModel(Model model) {
        model.addAttribute("allArtists", artistService.getAllArtistsSortedByName());
        model.addAttribute("allRegions", Region.values());
        model.addAttribute("allGenres", MusicGenre.values());
        model.addAttribute("allAgeRestrictions", AgeRestriction.values());
        String kakaoMapsKey = kakaoMapsProperties.key();
        if (kakaoMapsKey == null || kakaoMapsKey.isBlank()) {
            // 브라우저 콘솔에만 에러가 남고 서버 로그엔 흔적이 없어 놓치기 쉬움
            log.warn("[Maps] KAKAO_MAPS_KEY가 설정되지 않아 관리자 페이지 지도가 표시되지 않습니다.");
        }
        model.addAttribute("kakaoMapsKey", kakaoMapsKey);
    }

    @GetMapping("/{id}")
    public String festivalDetail(@PathVariable Long id,
                                 @RequestParam(required = false) String section,
                                 @ModelAttribute FestivalListParams params,
                                 Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> {
                    FestivalDetailDto detail = festivalDetailAggregationService.getDetail(id);
                    model.addAttribute("festival",                   detail.festival());
                    model.addAttribute("participatingArtists",       detail.participatingArtists());
                    model.addAttribute("participatingArtistsByName", detail.participatingArtistsByName());
                    model.addAttribute("timetableEntries",           detail.timetableEntries());
                    model.addAttribute("timetableInputBatches",      detail.timetableInputBatches());
                    model.addAttribute("timetableByArtist",          detail.timetableByArtist());
                    model.addAttribute("stages",                     detail.stages());
                    model.addAttribute("booths",                     detail.booths());
                    model.addAttribute("allBoothTypes",              detail.allBoothTypes());
                    model.addAttribute("ticketLinks",                detail.ticketLinks());
                    model.addAttribute("googleMapsKey",              detail.googleMapsKey());
                    model.addAttribute("setlistCounts",              detail.setlistCounts());
                    model.addAttribute("announcementStageName",          detail.announcementStageName());
                    model.addAttribute("defaultPerformanceMinutes",  PerformanceTime.DEFAULT_MINUTES);
                    model.addAttribute("createMissingStagesLabel",   TimetableBulkService.CREATE_MISSING_STAGES_LABEL);
                    model.addAttribute("saveUnregisteredLabel",      ArtistCandidateService.SAVE_UNREGISTERED_LABEL);
                    model.addAttribute("ticketLinkBulkMax",          TicketLinkBulkService.MAX_LINES);
                    model.addAttribute("ratingStats",                detail.ratingStats());
                    AdminReviewDto festivalReview = adminReviewService.getReview(AdminReviewTarget.FESTIVAL, id);
                    AdminReviewDto lineupReview = adminReviewService.getReview(AdminReviewTarget.LINEUP, id);
                    model.addAttribute("festivalReview", festivalReview);
                    model.addAttribute("lineupReview", lineupReview);
                    model.addAttribute("checklistItems", FestivalChecklistItem.of(detail, festivalReview, lineupReview));
                    model.addAttribute("setlistReviews", adminReviewService.getReviews(AdminReviewTarget.SETLIST,
                            detail.participatingArtists().stream().map(ArtistFestivalResponseDto::getArtistFestivalId).toList()));
                    model.addAttribute("returnUrl", params.toListUrl());
                    model.addAttribute("detailSections", DETAIL_SECTIONS);
                    model.addAttribute("section", DETAIL_SECTIONS.containsKey(section) ? section : null);
                },
                "admin/festival/detail",
                e -> log.error("페스티벌 상세 조회 실패. id={}", id, e),
                "페스티벌 정보를 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/festivals",
                ra);
    }
}
