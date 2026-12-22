package com.feple.feple_backend.admin.artist;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.festival.AdminFestivalRedirects;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.BulkInputRequest;
import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.admin.support.BulkInputTask;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.service.ArtistService;
import com.feple.feple_backend.artist.song.entity.ArtistFestivalSong;
import com.feple.feple_backend.artist.song.service.SetlistAdminService;
import com.feple.feple_backend.artist.song.service.SetlistBulkService;
import com.feple.feple_backend.artist.song.service.SongService;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.ARTISTS)
@Controller
@RequestMapping("/admin/artists/{artistId}/setlist")
@RequiredArgsConstructor
public class ArtistSetlistAdminController {

    // 화면의 "곡명 붙여 넣기" 폼 id(setlist/edit.html)
    static final String BULK_INPUT_FORM_ID = "appearance-setlist-bulk-form";

    private final SongService songService;
    private final SetlistAdminService setlistAdminService;
    private final ArtistService artistService;
    private final ArtistFestivalService artistFestivalService;
    private final AdminReviewService adminReviewService;
    private final SetlistBulkService setlistBulkService;
    private final AdminLogService adminLogService;
    private final BulkInputRunner bulkInputRunner;

    @GetMapping
    public String setlistIndex(@PathVariable Long artistId, Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> {
                    ArtistResponseDto artist = artistService.getArtistById(artistId);
                    List<ArtistFestival> appearances = artistFestivalService.getAppearancesByArtistId(artistId);
                    model.addAttribute("artist", artist);
                    model.addAttribute("appearances", appearances);
                },
                "admin/artist/setlist/index",
                e -> log.error("셋리스트 목록 조회 실패: artistId={}", artistId, e),
                "정보를 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/artists",
                ra);
    }

    @GetMapping("/{artistFestivalId}")
    public String setlistEdit(@PathVariable Long artistId,
                              @PathVariable Long artistFestivalId,
                              @RequestParam(required = false) Long festivalId,
                              Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> {
                    ArtistResponseDto artist = artistService.getArtistById(artistId);
                    ArtistFestival artistFestival = artistFestivalService.getArtistFestivalByIdAndArtistId(artistFestivalId, artistId);

                    List<ArtistFestivalSong> currentSetlist = setlistAdminService.getSetlist(artistFestivalId);
                    Set<Long> selectedSongIds = new HashSet<>();
                    currentSetlist.forEach(afs -> selectedSongIds.add(afs.getSongId()));

                    model.addAttribute("artist", artist);
                    model.addAttribute("artistFestival", artistFestival);
                    model.addAttribute("songs", songService.getSongsByArtistId(artistId));
                    model.addAttribute("selectedSongIds", selectedSongIds);
                    model.addAttribute("festivalId", festivalId);
                    model.addAttribute("review", adminReviewService.getReview(AdminReviewTarget.SETLIST, artistFestivalId));
                },
                "admin/artist/setlist/edit",
                e -> log.error("셋리스트 편집 조회 실패: artistId={}, afId={}", artistId, artistFestivalId, e),
                "정보를 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/artists",
                ra);
    }

    @PostMapping("/{artistFestivalId}")
    public String setlistSave(@PathVariable Long artistId,
                              @PathVariable Long artistFestivalId,
                              @RequestParam(value = "songIds", required = false) Set<Long> songIds,
                              @RequestParam(required = false) Long festivalId,
                              @ModelAttribute AdminReviewDto review,
                              RedirectAttributes ra) {
        if (!artistFestivalService.existsByIdAndArtistId(artistFestivalId, artistId)) {
            ra.addFlashAttribute("errorMessage", "해당 아티스트의 셋리스트가 아닙니다.");
            return "redirect:/admin/artists/" + artistId + "/setlist";
        }
        Set<Long> ids = songIds != null ? songIds : Set.of();
        AdminActionUtils.tryAction(
                () -> {
                    review.validate();
                    setlistAdminService.saveSetlist(artistFestivalId, ids);
                    adminReviewService.saveReview(AdminReviewTarget.SETLIST, artistFestivalId, review);
                    adminLogService.log(AdminAction.ARTIST_SETLIST_SAVE, "ARTIST", artistId, "afId=" + artistFestivalId + " songs=" + ids.size());
                },
                "셋리스트가 저장되었습니다.",
                e -> log.error("셋리스트 저장 실패: artistId={}, afId={}", artistId, artistFestivalId, e),
                "저장 중 오류가 발생했습니다.",
                ra);
        if (festivalId != null) {
            return AdminFestivalRedirects.setlist(festivalId);
        }
        return "redirect:/admin/artists/" + artistId + "/setlist";
    }

    // 곡명 목록을 붙여 넣어 셋리스트에 추가한다. 결과는 줄마다 보여 주고, 같은 편집 화면으로 돌아와 체크 상태를 확인하게 한다.
    @PostMapping("/{artistFestivalId}/bulk")
    public String addSongsInBulk(@PathVariable Long artistId,
                                 @PathVariable Long artistFestivalId,
                                 @RequestParam(defaultValue = "") String songTitles,
                                 @RequestParam(required = false) String sourceUrl,
                                 @RequestParam(required = false) Long festivalId,
                                 HttpServletRequest request,
                                 RedirectAttributes ra) {
        if (!artistFestivalService.existsByIdAndArtistId(artistFestivalId, artistId)) {
            ra.addFlashAttribute("errorMessage", "해당 아티스트의 셋리스트가 아닙니다.");
            return "redirect:/admin/artists/" + artistId + "/setlist";
        }
        bulkInputRunner.run(BulkInputRequest.from(request, BULK_INPUT_FORM_ID, "songTitles"),
                BulkInputTask.of(() -> setlistBulkService.addSongsToAppearance(artistFestivalId, songTitles, sourceUrl),
                                e -> log.error("셋리스트 붙여넣기 실패: artistId={}, afId={}", artistId, artistFestivalId, e),
                                "셋리스트 붙여넣기 중 오류가 발생했습니다.")
                        .whenSaved(result -> adminLogService.log(AdminAction.ARTIST_SETLIST_SAVE, "ARTIST", artistId,
                                "afId=" + artistFestivalId + " 붙여넣기 " + result.getSummary()))
                        .checkedBy("이 공연의 셋리스트 곡 수", () -> setlistBulkService.countSongsInAppearance(artistFestivalId)),
                ra);
        return "redirect:/admin/artists/" + artistId + "/setlist/" + artistFestivalId
                + (festivalId != null ? "?festivalId=" + festivalId : "");
    }
}
