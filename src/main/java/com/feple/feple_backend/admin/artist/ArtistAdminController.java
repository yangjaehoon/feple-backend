package com.feple.feple_backend.admin.artist;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.artistcandidate.CandidateRedirects;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.ocr.UnmatchedArtistSuggestionService;
import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.review.ReviewBulkAction;
import com.feple.feple_backend.admin.scraper.RemoteImageFetcher;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.AdminConstants;
import com.feple.feple_backend.admin.support.BindingResultUtils;
import com.feple.feple_backend.artist.dto.ArtistAdminListQuery;
import com.feple.feple_backend.artist.dto.ArtistDataGap;
import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artist.service.ArtistService;
import com.feple.feple_backend.artist.suggestion.service.ArtistSuggestionAdminService;
import com.feple.feple_backend.artistcandidate.entity.CandidateNames;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateRegistrationService;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.global.MusicGenre;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.global.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.ARTISTS)
@Controller
@RequestMapping("/admin/artists")
@RequiredArgsConstructor
public class ArtistAdminController {

    private final ArtistService artistService;
    private final ArtistAdminService artistAdminService;
    private final ArtistSuggestionAdminService artistSuggestionAdminService;
    private final UnmatchedArtistSuggestionService unmatchedArtistSuggestionService;
    private final ArtistCandidateService artistCandidateService;
    private final ArtistCandidateRegistrationService artistCandidateRegistrationService;
    private final AdminReviewService adminReviewService;
    private final RemoteImageFetcher remoteImageFetcher;
    private final AdminLogService adminLogService;

    @GetMapping("/new")
    public String showCreateForm(@RequestParam(required = false) String name,
                                 @ModelAttribute SuggestionRefs refs,
                                 Model model,
                                 RedirectAttributes ra) {
        ArtistRequestDto dto = new ArtistRequestDto();
        if (name != null && !name.isBlank()) {
            dto.setName(name.trim());
        }
        if (refs.candidateId() != null) {
            try {
                fillFromCandidate(dto, artistCandidateService.getNames(refs.candidateId()));
            } catch (InvalidRequestException | ResourceNotFoundException e) {
                ra.addFlashAttribute("errorMessage", e.getMessage());
                return CandidateRedirects.list();
            }
        }
        model.addAttribute("artist", dto);
        model.addAttribute("review", AdminReviewDto.EMPTY);
        addSuggestionRefs(model, refs);
        addGenreOptions(model);
        return "admin/artist/create";
    }

    private static void fillFromCandidate(ArtistRequestDto dto, CandidateNames names) {
        dto.setName(names.name());
        dto.setNameEn(names.nameEn());
        dto.setAliases(names.aliases());
    }

    @PostMapping("/new")
    public String createArtist(@Valid @ModelAttribute("artist") ArtistRequestDto dto,
                               BindingResult bindingResult,
                               @RequestParam(value = "profileImageFile", required = false) MultipartFile profileImageFile,
                               @ModelAttribute SuggestionRefs refs,
                               @ModelAttribute("review") AdminReviewDto review,
                               @RequestParam(defaultValue = "false") boolean duplicateConfirmed,
                               Model model,
                               RedirectAttributes ra) {
        // 다른 오류로 폼을 다시 그려도 중복 확인 체크가 풀리지 않게 한다
        model.addAttribute("duplicateConfirmed", duplicateConfirmed);
        if (!hasProfileImage(profileImageFile, dto)) {
            bindingResult.rejectValue("profileImageKey", "profileImageFile.required",
                    "프로필 이미지는 필수입니다. 파일을 올리거나 이미지 주소를 입력해주세요.");
        }
        if (bindingResult.hasErrors()) {
            return renderCreateFormWithError(BindingResultUtils.extractErrorMessages(bindingResult), refs, model);
        }

        try {
            List<ArtistResponseDto> duplicates = duplicateConfirmed ? List.of() : artistAdminService.findDuplicates(dto);
            if (!duplicates.isEmpty()) {
                model.addAttribute("duplicateArtists", duplicates);
                return renderCreateFormWithError(List.of("이름·영어 이름·별명이 같은 아티스트가 이미 있습니다. "
                        + "다른 아티스트라면 아래에서 확인한 뒤 다시 등록해주세요. (이미지 파일은 다시 선택해야 합니다)"), refs, model);
            }
            review.validate();
            uploadProfileImage(profileImageFile, dto);
            if (refs.candidateId() != null) {
                return registerCandidate(refs.candidateId(), dto, review, ra);
            }
            Long artistId = artistAdminService.createArtist(dto);
            adminLogService.log(AdminAction.ARTIST_CREATE, "ARTIST", artistId, dto.getName());
            saveInitialReview(artistId, review);
            resolveSourceSuggestion(refs, artistId);
            ra.addFlashAttribute("successMessage", "'" + dto.getName() + "' 아티스트가 등록되었습니다.");
        } catch (InvalidRequestException e) {
            return renderCreateFormWithError(List.of(e.getMessage()), refs, model);
        } catch (Exception e) {
            log.error("아티스트 등록 실패 name={}", dto.getName(), e);
            return renderCreateFormWithError(List.of("등록 중 오류가 발생했습니다. 다시 시도해주세요."), refs, model);
        }
        return "redirect:/admin/artists";
    }

    // 아티스트 생성과 출연 기록 이전을 한 트랜잭션으로 처리하고, 옮긴 결과를 후보 상세 화면에 보여준다
    private String registerCandidate(Long candidateId, ArtistRequestDto dto, AdminReviewDto review,
                                     RedirectAttributes ra) {
        ArtistCandidateRegistrationService.Result result =
                artistCandidateRegistrationService.registerAsNewArtist(candidateId, dto);
        adminLogService.log(AdminAction.ARTIST_CREATE, "ARTIST", result.artistId(), dto.getName());
        adminLogService.log(AdminAction.ARTIST_CANDIDATE_REGISTER, "ARTIST_CANDIDATE", candidateId,
                "artistId=" + result.artistId() + " 출연 기록 " + result.transfer().getSummary());
        saveInitialReview(result.artistId(), review);
        ra.addFlashAttribute("successMessage",
                result.successMessage("'" + dto.getName() + "' 아티스트를 등록하고 출연 기록을 옮겼습니다."));
        ra.addFlashAttribute("bulkResult", result.transfer());
        return CandidateRedirects.detail(candidateId);
    }

    private static boolean hasFile(MultipartFile file) {
        return file != null && !file.isEmpty();
    }

    private static boolean hasProfileImage(MultipartFile file, ArtistRequestDto dto) {
        return hasFile(file) || StringUtils.hasText(dto.getProfileImageUrl());
    }

    /** 올린 파일이 있으면 파일을, 없으면 적어 준 주소의 이미지를 저장한다. 둘 다 없으면 이미지를 바꾸지 않는다. */
    private void uploadProfileImage(MultipartFile file, ArtistRequestDto dto) throws IOException {
        if (!hasProfileImage(file, dto)) return;
        MultipartFile image = hasFile(file) ? file : remoteImageFetcher.fetch(dto.getProfileImageUrl());
        dto.setProfileImageKey(artistAdminService.uploadProfile(image, dto.getName()));
    }

    // 아티스트는 이미 등록됐으므로 검수 정보 저장 실패로 등록 폼을 다시 보여주지 않는다(중복 등록 방지).
    private void saveInitialReview(Long artistId, AdminReviewDto review) {
        try {
            adminReviewService.saveReview(AdminReviewTarget.ARTIST, artistId, review);
        } catch (Exception e) {
            log.warn("등록한 아티스트의 검수 정보 저장 실패: artistId={}", artistId, e);
        }
    }

    private static String renderCreateFormWithError(List<String> errors, SuggestionRefs refs, Model model) {
        model.addAttribute("errors", errors);
        addSuggestionRefs(model, refs);
        addGenreOptions(model);
        return "admin/artist/create";
    }

    // 아티스트 신청/미매칭 제안 목록의 "아티스트 등록" 링크로 이 폼에 들어온 경우, 생성 성공 시
    // 그 출처를 자동으로 해소한다 — 관리자가 승인 모달에 ID를 다시 입력하거나 제안을 수동으로
    // 지우지 않아도 되게 하기 위함. 아티스트는 이미 생성됐으므로 해소 실패는 경고만 남기고 넘어간다.
    private void resolveSourceSuggestion(SuggestionRefs refs, Long artistId) {
        Long suggestionId = refs.suggestionId();
        if (suggestionId != null) {
            try {
                artistSuggestionAdminService.approve(suggestionId, artistId);
                adminLogService.log(AdminAction.ARTIST_SUGGESTION_APPROVE, "ARTIST_SUGGESTION", suggestionId, null);
            } catch (Exception e) {
                log.warn("아티스트 신청 자동 승인 실패: suggestionId={}, artistId={}", suggestionId, artistId, e);
            }
        }
        Long unmatchedSuggestionId = refs.unmatchedSuggestionId();
        if (unmatchedSuggestionId != null) {
            try {
                unmatchedArtistSuggestionService.delete(unmatchedSuggestionId);
                adminLogService.log(AdminAction.UNMATCHED_SUGGESTION_DELETE, "UNMATCHED_SUGGESTION", unmatchedSuggestionId, null);
            } catch (Exception e) {
                log.warn("미매칭 아티스트 제안 자동 삭제 실패: id={}", unmatchedSuggestionId, e);
            }
        }
    }

    private static void addSuggestionRefs(Model model, SuggestionRefs refs) {
        model.addAttribute("suggestionId", refs.suggestionId());
        model.addAttribute("unmatchedSuggestionId", refs.unmatchedSuggestionId());
        model.addAttribute("candidateId", refs.candidateId());
    }

    @GetMapping
    public String listArtists(@ModelAttribute ArtistListParams params, Model model) {
        Page<ArtistResponseDto> artistsPage = artistAdminService.getAdminArtistList(
                new ArtistAdminListQuery(params.sort(), params.keyword(), params.genre(), params.gap(), params.page()));
        model.addAttribute("artistsPage", artistsPage);
        model.addAttribute("artists", artistsPage.getContent());
        model.addAttribute("keyword", params.keyword());
        model.addAttribute("sort", params.sort());
        model.addAttribute("genre", params.genre());
        model.addAttribute("gap", params.gap());
        model.addAttribute("allGaps", ArtistDataGap.values());
        model.addAttribute("bulkActions", ReviewBulkAction.values());
        model.addAttribute("artistReviews", adminReviewService.getReviews(AdminReviewTarget.ARTIST,
                artistsPage.getContent().stream().map(ArtistResponseDto::getId).toList()));
        addGenreOptions(model);
        model.addAttribute("suggestions", artistSuggestionAdminService.getPendingSuggestionsPreview(AdminConstants.SUGGESTION_PREVIEW_SIZE));
        model.addAttribute("processedSuggestions", artistSuggestionAdminService.getProcessedSuggestionsPreview(AdminConstants.SUGGESTION_PREVIEW_SIZE));
        model.addAttribute("processedSuggestionsTotal", artistSuggestionAdminService.getProcessedCount());
        return "admin/artist/list";
    }

    // ArtistSuggestionAdminController.dismiss와 동작은 같고 리다이렉트 대상만 다르다 —
    // 아티스트 목록 화면(/admin/artists)에서 기각했을 때 신청 목록이 아니라 원래 보던 화면으로
    // 돌아가야 하므로 분리해 둔다(SongRequestAdminController/ArtistSongAdminController와 동일 사유).
    @PostMapping("/suggestions/{id}/dismiss")
    public String dismissSuggestion(@PathVariable Long id,
                                    @RequestParam(defaultValue = "") String processNote,
                                    RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistSuggestionAdminService.dismiss(id, processNote.isBlank() ? null : processNote.trim());
                    adminLogService.log(AdminAction.ARTIST_SUGGESTION_DISMISS, "ARTIST_SUGGESTION", id, null);
                },
                "아티스트 신청이 처리되었습니다.",
                e -> log.error("아티스트 신청 처리 실패: {}", id, e),
                AdminConstants.MSG_PROCESS_ERROR,
                ra);
        return "redirect:/admin/artists";
    }

    @GetMapping("/photos")
    public String photoManagement(Model model) {
        // getArtistRanking()은 weeklyScore 상위 상한(200)까지만 반환해 랭킹 밖 아티스트가
        // 누락될 수 있다 — 사진 관리는 전체 아티스트를 다뤄야 하므로 이름순 전체 목록을 쓴다.
        model.addAttribute("artists", artistAdminService.getAllArtistsSortedByName());
        return "admin/artist/photos";
    }

    @PostMapping("/{id}/photo")
    public String updatePhoto(@PathVariable Long id,
                              @RequestParam("profileImageFile") MultipartFile file,
                              RedirectAttributes ra) {
        if (file == null || file.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "이미지를 선택해주세요.");
            return "redirect:/admin/artists/photos";
        }
        try {
            ArtistResponseDto artist = artistService.getArtistById(id);
            String imageKey = artistAdminService.uploadProfile(file, artist.getName());
            artistAdminService.updateArtistPhoto(id, imageKey);
            adminLogService.log(AdminAction.ARTIST_UPDATE, "ARTIST", id, artist.getName() + " 사진 변경");
            ra.addFlashAttribute("successMessage", "사진이 업데이트되었습니다.");
        } catch (Exception e) {
            log.error("아티스트 프로필 사진 업로드 실패 artistId={}", id, e);
            ra.addFlashAttribute("errorMessage", "사진 업로드에 실패했습니다. 다시 시도해주세요.");
        }
        return "redirect:/admin/artists/photos";
    }

    @GetMapping("/{id}/edit")
    public String showEditForm(@PathVariable Long id,
                               @ModelAttribute ArtistListParams params,
                               Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> {
                    addEditFormModel(model, id, params);
                    model.addAttribute("review", adminReviewService.getReview(AdminReviewTarget.ARTIST, id));
                    model.addAttribute("artist", artistAdminService.getArtistForEdit(id));
                },
                "admin/artist/edit",
                e -> log.error("아티스트 편집 폼 조회 실패 id={}", id, e),
                "아티스트 정보를 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/artists",
                ra);
    }

    @PostMapping("/{id}/edit")
    public String updateArtist(@PathVariable Long id,
                               @Valid @ModelAttribute("artist") ArtistRequestDto dto,
                               BindingResult bindingResult,
                               @RequestParam(value = "profileImageFile", required = false) MultipartFile profileImageFile,
                               @ModelAttribute("review") AdminReviewDto review,
                               @ModelAttribute ArtistListParams params,
                               Model model,
                               RedirectAttributes ra) {
        if (bindingResult.hasErrors()) {
            return renderEditFormWithError(BindingResultUtils.extractErrorMessages(bindingResult), id, params, model);
        }
        try {
            review.validate();
            uploadProfileImage(profileImageFile, dto);
            artistAdminService.updateArtist(id, dto);
            adminReviewService.saveReview(AdminReviewTarget.ARTIST, id, review);
            adminLogService.log(AdminAction.ARTIST_UPDATE, "ARTIST", id, dto.getName());
            ra.addFlashAttribute("successMessage", "아티스트 정보가 수정되었습니다.");
        } catch (InvalidRequestException e) {
            return renderEditFormWithError(List.of(e.getMessage()), id, params, model);
        } catch (ResourceNotFoundException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        } catch (Exception e) {
            log.error("아티스트 수정 실패 id={}", id, e);
            ra.addFlashAttribute("errorMessage", AdminConstants.MSG_UPDATE_ERROR);
        }
        return "redirect:" + params.toListUrl();
    }

    private static void addGenreOptions(Model model) {
        model.addAttribute("allGenres", MusicGenre.values());
    }

    private void addEditFormModel(Model model, Long id, ArtistListParams params) {
        model.addAttribute("artistId", id);
        model.addAttribute("page", params.page());
        model.addAttribute("keyword", params.keyword());
        model.addAttribute("sort", params.sort());
        model.addAttribute("genre", params.genre());
        model.addAttribute("gap", params.gap());
        addGenreOptions(model);
    }

    private String renderEditFormWithError(List<String> errors, Long id, ArtistListParams params, Model model) {
        addEditFormModel(model, id, params);
        model.addAttribute("errors", errors);
        return "admin/artist/edit";
    }

    @PostMapping("/{id}/delete")
    public String deleteArtist(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistAdminService.deleteArtist(id);
                    adminLogService.log(AdminAction.ARTIST_DELETE, "ARTIST", id, null);
                },
                "아티스트가 삭제되었습니다.",
                e -> log.error("아티스트 삭제 실패. id={}", id, e),
                AdminConstants.MSG_DELETE_ERROR,
                ra);
        return "redirect:/admin/artists";
    }

    @GetMapping("/deleted")
    public String deletedArtists(Model model) {
        model.addAttribute("artists", artistAdminService.getDeletedArtists());
        return "admin/artist/deleted";
    }

    @PostMapping("/{id}/restore")
    public String restoreArtist(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistAdminService.restoreArtist(id);
                    adminLogService.log(AdminAction.ARTIST_RESTORE, "ARTIST", id, null);
                },
                "아티스트가 복구되었습니다.",
                e -> log.error("아티스트 복구 실패. id={}", id, e),
                AdminConstants.MSG_RESTORE_ERROR,
                ra);
        return "redirect:/admin/artists/deleted";
    }
}
