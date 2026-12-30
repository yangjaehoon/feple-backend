package com.feple.feple_backend.admin.artistcandidate;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistcandidate.dto.CandidateDetailDto;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateNames;
import com.feple.feple_backend.artistcandidate.entity.CandidateStatus;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateRegistrationService;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 후보 아티스트 — 타임테이블·라인업 일괄 입력에서 등록되지 않은 이름을 출연 기록과 함께 쌓아 둔 목록.
 * 서로 다른 페스티벌에 여러 번 나온 후보를 정식 아티스트로 등록하거나 기존 아티스트에 병합한다.
 */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.ARTISTS)
@Controller
@RequiredArgsConstructor
@RequestMapping(CandidateRedirects.BASE)
public class ArtistCandidateAdminController {

    private static final String TARGET_TYPE = "ARTIST_CANDIDATE";

    private final ArtistCandidateService artistCandidateService;
    private final ArtistCandidateRegistrationService artistCandidateRegistrationService;
    private final ArtistAdminService artistAdminService;
    private final AdminLogService adminLogService;

    @GetMapping
    public String list(@ModelAttribute CandidateListParams params, Model model) {
        model.addAttribute("candidates", artistCandidateService.search(params.toQuery()));
        model.addAttribute("params", params);
        model.addAttribute("allStatuses", CandidateStatus.values());
        model.addAttribute("readyCount", ArtistCandidate.READY_FESTIVAL_COUNT);
        model.addAttribute("bulkActions", CandidateBulkAction.values());
        model.addAttribute("bulkMax", ArtistCandidateService.BULK_MAX);
        return "admin/artist-candidate/list";
    }

    // 일괄 입력을 거치지 않고 후보를 직접 만든다. 만들면 그 후보 상세로, 실패하면 목록으로 돌아간다.
    @PostMapping
    public String create(@ModelAttribute CandidateNames names, RedirectAttributes ra) {
        AtomicReference<Long> createdId = new AtomicReference<>();
        AdminActionUtils.tryAction(
                () -> {
                    createdId.set(artistCandidateService.create(names));
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_CREATE, TARGET_TYPE, createdId.get(), names.name());
                },
                "후보를 추가했습니다. 일괄 입력에서 같은 이름이 나오면 이 후보에 출연 기록이 쌓입니다.",
                e -> log.error("후보 아티스트 추가 실패: name={}", names.name(), e),
                "후보를 추가하는 중 오류가 발생했습니다.",
                ra);
        return createdId.get() != null ? CandidateRedirects.detail(createdId.get()) : CandidateRedirects.list();
    }

    // 목록에서 고른 후보들을 한꺼번에 제외하거나 삭제하고, 보던 조건 그대로 목록으로 돌아간다
    @PostMapping("/bulk")
    public String bulk(@ModelAttribute CandidateBulkForm form, @ModelAttribute CandidateListParams params,
                       RedirectAttributes ra) {
        AdminActionUtils.tryActionWithResult(
                () -> applyBulk(form),
                changed -> "선택한 " + form.selectedCount() + "명 중 " + changed + "명을 "
                        + bulkResultVerb(form.action()) + ".",
                e -> log.error("후보 아티스트 일괄 작업 실패: action={}, ids={}", form.action(), form.ids(), e),
                "후보를 한꺼번에 처리하는 중 오류가 발생했습니다.",
                ra);
        return "redirect:" + params.toListUrl();
    }

    private int applyBulk(CandidateBulkForm form) {
        if (form.action() == null) {
            throw new InvalidRequestException("적용할 작업을 골라주세요.");
        }
        return switch (form.action()) {
            case DELETE -> {
                int deleted = artistCandidateService.deleteAll(form.ids());
                adminLogService.log(AdminAction.ARTIST_CANDIDATE_BULK_DELETE, TARGET_TYPE, null,
                        "삭제 " + deleted + "명, 선택 " + AdminActionUtils.describeIds(form.ids()));
                yield deleted;
            }
            case IGNORE -> {
                int ignored = artistCandidateService.ignoreAll(form.ids());
                adminLogService.log(AdminAction.ARTIST_CANDIDATE_BULK_IGNORE, TARGET_TYPE, null,
                        "제외 " + ignored + "명, 선택 " + AdminActionUtils.describeIds(form.ids()));
                yield ignored;
            }
        };
    }

    private static String bulkResultVerb(CandidateBulkAction action) {
        return switch (action) {
            case DELETE -> "삭제했습니다";
            // 등록 완료·이미 제외된 후보는 건너뛰므로 고른 수보다 적을 수 있다
            case IGNORE -> "후보에서 제외했습니다(등록 완료·이미 제외된 후보는 건너뜀)";
        };
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> addDetailModel(id, model),
                "admin/artist-candidate/detail",
                e -> log.error("후보 아티스트 상세 조회 실패: id={}", id, e),
                "후보 아티스트를 불러오는 중 오류가 발생했습니다.",
                CandidateRedirects.list(),
                ra);
    }

    // 이름이 같은 정식 아티스트가 있으면 새로 등록하지 않고 그 아티스트에 병합할 수 있게 함께 보여준다
    private void addDetailModel(Long id, Model model) {
        CandidateDetailDto candidate = artistCandidateService.getDetail(id);
        ArtistRequestDto names = ArtistRequestDto.builder().name(candidate.summary().name())
                .nameEn(candidate.summary().nameEn()).aliases(candidate.summary().aliases()).build();
        model.addAttribute("candidate", candidate);
        model.addAttribute("sameNameArtists", artistAdminService.findDuplicates(names));
        model.addAttribute("allArtists", artistAdminService.getAllArtistsSortedByName());
        model.addAttribute("mergeOptions", artistCandidateService.getMergeOptions(id));
        model.addAttribute("readyCount", ArtistCandidate.READY_FESTIVAL_COUNT);
    }

    @PostMapping("/{id}/edit")
    public String updateNames(@PathVariable Long id, @ModelAttribute CandidateNames names, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistCandidateService.updateNames(id, names);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_UPDATE, TARGET_TYPE, id, names.name());
                },
                "후보 이름을 저장했습니다.",
                e -> log.error("후보 아티스트 수정 실패: id={}", id, e),
                "후보 이름을 저장하는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.detail(id);
    }

    @PostMapping("/{id}/appearances/{appearanceId}/delete")
    public String deleteAppearance(@PathVariable Long id, @PathVariable Long appearanceId, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistCandidateService.deleteAppearance(id, appearanceId);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_APPEARANCE_DELETE, TARGET_TYPE, id,
                            "appearanceId=" + appearanceId);
                },
                "출연 기록을 삭제했습니다.",
                e -> log.error("후보 출연 기록 삭제 실패: id={}, appearanceId={}", id, appearanceId, e),
                "출연 기록을 삭제하는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.detail(id);
    }

    // 잘못 만들었거나 오타로 생긴 후보를 출연 기록째 지운다. 결과 메시지는 목록 위에 보인다.
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistCandidateService.delete(id);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_DELETE, TARGET_TYPE, id, null);
                },
                "후보를 삭제했습니다.",
                e -> log.error("후보 아티스트 삭제 실패: id={}", id, e),
                "후보를 삭제하는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.list();
    }

    @PostMapping("/{id}/ignore")
    public String ignore(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistCandidateService.ignore(id);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_IGNORE, TARGET_TYPE, id, null);
                },
                "후보에서 제외했습니다. 같은 이름이 다시 입력되면 이 후보에 기록이 쌓입니다.",
                e -> log.error("후보 아티스트 제외 실패: id={}", id, e),
                "후보에서 제외하는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.detail(id);
    }

    @PostMapping("/{id}/restore")
    public String restore(@PathVariable Long id, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistCandidateService.restorePending(id);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_RESTORE, TARGET_TYPE, id, null);
                },
                "다시 후보로 되돌렸습니다.",
                e -> log.error("후보 아티스트 되돌리기 실패: id={}", id, e),
                "후보로 되돌리는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.detail(id);
    }

    // sourceId 후보를 이 후보(id)로 합친다
    @PostMapping("/{id}/merge")
    public String mergeCandidate(@PathVariable Long id, @RequestParam Long sourceId, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistCandidateService.merge(id, sourceId);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_MERGE, TARGET_TYPE, id, "sourceId=" + sourceId);
                },
                "후보를 합쳤습니다. 합친 후보의 이름은 별명으로 남았습니다.",
                e -> log.error("후보 아티스트 합치기 실패: id={}, sourceId={}", id, sourceId, e),
                "후보를 합치는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.detail(id);
    }

    // 새로 등록하지 않고 이미 있는 아티스트로 출연 기록을 옮긴다. 옮긴 결과는 줄마다 보여준다.
    @PostMapping("/{id}/merge-artist")
    public String mergeIntoArtist(@PathVariable Long id, @RequestParam Long artistId, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    ArtistCandidateRegistrationService.Result result =
                            artistCandidateRegistrationService.mergeIntoArtist(id, artistId);
                    adminLogService.log(AdminAction.ARTIST_CANDIDATE_REGISTER, TARGET_TYPE, id,
                            "기존 아티스트 병합 artistId=" + artistId + " 출연 기록 " + result.transfer().getSummary());
                    ra.addFlashAttribute("successMessage", result.successMessage(
                            "'" + result.artistName() + "' 아티스트에 병합하고 출연 기록을 옮겼습니다."));
                    ra.addFlashAttribute("bulkResult", result.transfer());
                },
                null,
                e -> log.error("후보 아티스트 병합 실패: id={}, artistId={}", id, artistId, e),
                "기존 아티스트에 병합하는 중 오류가 발생했습니다.",
                ra);
        return CandidateRedirects.detail(id);
    }
}
