package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.BulkInputRequest;
import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.admin.support.BulkInputTask;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalCreateRequestDto;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.artistfestival.service.LineupBulkService;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import com.feple.feple_backend.festival.service.FestivalAdminService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.FESTIVALS)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/festivals/{festivalId}/artists")
public class FestivalArtistAdminController {

    private static final String BATCH_FAILURE_HINT =
            "같은 날짜를 두 번 입력했거나, 타임테이블이 있는 날짜를 지웠거나, 등록되지 않은 스테이지인지 확인해 주세요.";

    // 화면의 "라인업 한 번에 입력" 폼 id(detail-artists-fragment.html)
    static final String BULK_INPUT_FORM_ID = "lineup-bulk-form";

    private final FestivalAdminService festivalService;
    private final ArtistAdminService artistService;
    private final ArtistFestivalService artistFestivalService;
    private final LineupBulkService lineupBulkService;
    private final AdminLogService adminLogService;
    private final BulkInputRunner bulkInputRunner;

    @GetMapping("/new")
    public String addArtistForm(@PathVariable Long festivalId, Model model) {
        FestivalResponseDto festival = festivalService.getFestival(festivalId);
        List<ArtistResponseDto> allArtists = artistService.getAllArtistsSortedByName();

        Set<Long> participatingIds = artistFestivalService.getArtistFestivals(festivalId)
                .stream()
                .map(ArtistFestivalResponseDto::getArtistId)
                .collect(Collectors.toSet());

        model.addAttribute("festival", festival);
        model.addAttribute("allArtists", allArtists);
        model.addAttribute("participatingIds", participatingIds);
        model.addAttribute("request", new ArtistFestivalCreateRequestDto());
        return "admin/festival/artist-form";
    }

    @PostMapping
    public String addArtistToFestival(
            @PathVariable Long festivalId,
            @RequestParam(value = "artistIds", required = false) List<Long> artistIds,
            RedirectAttributes ra) {
        if (artistIds == null || artistIds.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "아티스트를 한 명 이상 선택해주세요.");
            return "redirect:/admin/festivals/" + festivalId + "/artists/new";
        }
        AdminActionUtils.tryAction(
                () -> {
                    ArtistFestivalService.LinkArtistsResult result =
                            artistFestivalService.linkArtistsToFestival(festivalId, artistIds);
                    applyFlashMessage(result, ra);
                    if (result.added() > 0) {
                        adminLogService.log(AdminAction.FESTIVAL_ARTIST_ADD, "FESTIVAL", festivalId, result.added() + "명 추가");
                    }
                },
                null,
                e -> log.error("아티스트 연결 실패 festivalId={}", festivalId, e),
                "아티스트 추가 중 오류가 발생했습니다.",
                ra);
        return AdminFestivalRedirects.detail(festivalId);
    }

    // "날짜, 아티스트" 줄로 라인업을 한 번에 넣는다. 결과는 줄마다 보여준다(fragments :: alerts의 bulkResult).
    @PostMapping("/bulk")
    public String addLineupInBulk(@PathVariable Long festivalId,
                                  @ModelAttribute LineupBulkForm form,
                                  HttpServletRequest request,
                                  RedirectAttributes ra) {
        bulkInputRunner.run(BulkInputRequest.from(request, BULK_INPUT_FORM_ID, "lineupText"),
                BulkInputTask.of(() -> lineupBulkService.addLineup(festivalId, form.toInput()),
                                e -> log.error("라인업 일괄 입력 실패: festivalId={}", festivalId, e),
                                "라인업 일괄 입력 중 오류가 발생했습니다.")
                        .whenSaved(result -> adminLogService.log(AdminAction.FESTIVAL_ARTIST_ADD, "FESTIVAL",
                                festivalId, "라인업 일괄 입력 " + result.getSummary()))
                        .checkedBy("라인업 출연(아티스트·날짜)과 후보 출연 기록 수",
                                () -> lineupBulkService.countLineupEntries(festivalId)),
                ra);
        return AdminFestivalRedirects.artists(festivalId);
    }

    private void applyFlashMessage(ArtistFestivalService.LinkArtistsResult result, RedirectAttributes ra) {
        if (result.added() == 0 && result.errors() == 0) {
            ra.addFlashAttribute("errorMessage", "선택한 아티스트가 이미 모두 참여 중입니다.");
        } else if (result.added() == 0) {
            ra.addFlashAttribute("errorMessage", "아티스트 추가에 실패했습니다. 다시 시도해주세요.");
        } else {
            StringBuilder msg = new StringBuilder(result.added() + "명의 아티스트가 추가되었습니다.");
            if (result.duplicates() > 0) msg.append(" (").append(result.duplicates()).append("명은 이미 참여 중)");
            if (result.errors() > 0) msg.append(" (").append(result.errors()).append("명 추가 실패)");
            ra.addFlashAttribute("successMessage", msg.toString());
        }
    }

    @GetMapping("/list")
    @ResponseBody
    public List<ArtistFestivalResponseDto> getFestivalArtists(@PathVariable Long festivalId) {
        return artistFestivalService.getArtistFestivals(festivalId);
    }

    @PostMapping("/batch-edit")
    public String batchUpdateLineup(@PathVariable Long festivalId,
                                    @RequestParam MultiValueMap<String, String> params,
                                    RedirectAttributes ra) {
        LineupGridForm form = LineupGridForm.from(params);
        if (!form.hasConsistentRows()) {
            ra.addFlashAttribute("errorMessage", "행 개수가 일치하지 않습니다. 새로고침 후 다시 시도해 주세요.");
            return AdminFestivalRedirects.artists(festivalId);
        }
        AdminActionUtils.tryAction(
                () -> {
                    ArtistFestivalService.BatchUpdateResult batchResult =
                            artistFestivalService.updateArtistFestivalsBatch(festivalId, form.toLineupUpdates());
                    applyBatchFlash(batchResult, ra);
                    if (batchResult.success() > 0) {
                        adminLogService.log(AdminAction.FESTIVAL_ARTIST_UPDATE, "FESTIVAL", festivalId,
                                batchResult.success() + "건 일괄 수정");
                    }
                },
                null,
                e -> log.error("라인업 일괄 수정 실패: festivalId={}", festivalId, e),
                "라인업 일괄 수정 중 오류가 발생했습니다.",
                ra);
        return AdminFestivalRedirects.artists(festivalId);
    }

    private void applyBatchFlash(ArtistFestivalService.BatchUpdateResult result, RedirectAttributes ra) {
        int errorCount = result.errors();
        int successCount = result.success();
        if (errorCount > 0 && successCount > 0) {
            ra.addFlashAttribute("errorMessage",
                    successCount + "건 수정 완료, " + errorCount + "건 실패. " + BATCH_FAILURE_HINT);
        } else if (errorCount > 0) {
            ra.addFlashAttribute("errorMessage", errorCount + "건 수정 실패. " + BATCH_FAILURE_HINT);
        } else {
            ra.addFlashAttribute("successMessage", "라인업이 일괄 수정되었습니다.");
        }
    }

    @PostMapping("/{artistFestivalId}/delete")
    public String removeArtistFromFestival(
            @PathVariable Long festivalId,
            @PathVariable Long artistFestivalId,
            RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    artistFestivalService.removeArtistFromFestival(festivalId, artistFestivalId);
                    adminLogService.log(AdminAction.FESTIVAL_ARTIST_REMOVE, "FESTIVAL", festivalId, "afId=" + artistFestivalId);
                },
                null,
                e -> log.error("아티스트 제거 실패: festivalId={}, afId={}", festivalId, artistFestivalId, e),
                "아티스트 제거 중 오류가 발생했습니다.",
                ra);
        return AdminFestivalRedirects.artists(festivalId);
    }

}
