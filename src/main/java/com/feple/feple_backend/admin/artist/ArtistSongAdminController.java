package com.feple.feple_backend.admin.artist;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.song.SongApproveMessage;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.AdminConstants;
import com.feple.feple_backend.admin.support.AdminPages;
import com.feple.feple_backend.admin.support.BindingResultUtils;
import com.feple.feple_backend.admin.support.BulkInputRequest;
import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.admin.support.BulkInputTask;
import com.feple.feple_backend.artist.service.ArtistService;
import com.feple.feple_backend.artist.song.dto.SaveSongDto;
import com.feple.feple_backend.artist.song.dto.SongResponseDto;
import com.feple.feple_backend.artist.song.dto.UpdateSongDto;
import com.feple.feple_backend.artist.song.service.SongAdminService;
import com.feple.feple_backend.artist.song.service.SongBulkService;
import com.feple.feple_backend.artist.song.service.SongRequestAdminService;
import com.feple.feple_backend.artist.song.service.SongService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 아티스트 상세 페이지의 "곡" 탭 전용 컨트롤러 — 곡 등록/삭제 + 해당 아티스트로
 * 범위가 한정된 노래 신청 승인/거절을 다룬다. 승인/거절 자체는
 * {@link SongRequestAdminService}에 위임하므로 {@link com.feple.feple_backend.admin.song.SongRequestAdminController}
 * (전체 아티스트 대상 노래 신청 목록/필터 페이지)와 도메인 로직을 공유하되,
 * 화면 진입 경로와 리다이렉트 대상(artistId 기준 vs status/page/keyword 기준)이 달라 별도 컨트롤러로 유지한다.
 */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.ARTISTS)
@Controller
@RequestMapping("/admin/artists/{artistId}/songs")
@RequiredArgsConstructor
public class ArtistSongAdminController {

    private static final int SONG_PAGE_SIZE = 50;


    // 화면의 "한 번에 등록" 폼 id(songs.html)
    static final String SONG_BULK_FORM_ID = "song-bulk-form";

    private final SongService songService;
    private final SongAdminService songAdminService;
    private final SongBulkService songBulkService;
    private final ArtistService artistService;
    private final SongRequestAdminService songRequestAdminService;
    private final AdminLogService adminLogService;
    private final BulkInputRunner bulkInputRunner;

    @GetMapping
    public String songsPage(@PathVariable Long artistId,
                            @RequestParam(required = false) String videoUrl,
                            @RequestParam(defaultValue = "0") int page,
                            Model model,
                            RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> {
                    model.addAttribute("artist", artistService.getArtistById(artistId));
                    // 곡이 많으면 화면이 길어져 AI 브라우저가 끝까지 읽지 못하므로 나눠 보여준다
                    Page<SongResponseDto> songsPage = AdminPages.slice(songService.getSongsByArtistId(artistId), page, SONG_PAGE_SIZE);
                    model.addAttribute("songsPage", songsPage);
                    model.addAttribute("songs", songsPage.getContent());
                    model.addAttribute("videoUrl", videoUrl);
                    model.addAttribute("pendingRequests", songRequestAdminService.getPendingRequests(artistId));
                    addPreview(videoUrl, model);
                },
                "admin/artist/songs",
                e -> log.error("아티스트 곡 목록 조회 실패 artistId={}", artistId, e),
                "곡 목록을 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/artists",
                ra);
    }

    // 미리보기 실패로 곡 목록까지 못 보게 되지 않도록, 이유만 화면에 남기고 페이지는 그대로 보여준다.
    private void addPreview(String videoUrl, Model model) {
        if (videoUrl == null || videoUrl.isBlank()) return;
        try {
            model.addAttribute("previewVideo", songAdminService.previewVideo(videoUrl));
        } catch (InvalidRequestException e) {
            model.addAttribute("previewError", e.getMessage());
        }
    }

    @PostMapping("/bulk")
    public String saveSongsInBulk(@PathVariable Long artistId,
                                  @RequestParam(defaultValue = "") String songText,
                                  HttpServletRequest request,
                                  RedirectAttributes ra) {
        bulkInputRunner.run(BulkInputRequest.from(request, SONG_BULK_FORM_ID, "songText"),
                BulkInputTask.of(() -> songBulkService.registerSongs(artistId, songText),
                                e -> log.error("곡 일괄 등록 실패 artistId={}", artistId, e),
                                "곡 일괄 등록 중 오류가 발생했습니다.")
                        .previewedBy(() -> songBulkService.previewSongs(artistId, songText))
                        .whenSaved(result -> adminLogService.log(AdminAction.ARTIST_SONG_CREATE, "ARTIST", artistId,
                                "일괄 등록 " + result.getSummary()))
                        .checkedBy("등록된 곡 수", () -> songService.getSongsByArtistId(artistId).size()),
                ra);
        return songsRedirect(artistId);
    }

    @PostMapping
    public String saveSong(@PathVariable Long artistId,
                           @Valid @ModelAttribute SaveSongDto dto,
                           BindingResult bindingResult,
                           RedirectAttributes ra) {
        if (bindingResult.hasErrors()) {
            ra.addFlashAttribute("errorMessage", BindingResultUtils.firstError(bindingResult));
            return songsRedirect(artistId);
        }
        AdminActionUtils.tryAction(
                () -> {
                    songAdminService.saveSong(artistId, dto);
                    adminLogService.log(AdminAction.ARTIST_SONG_CREATE, "ARTIST", artistId, dto.getTitle());
                },
                "'" + dto.getTitle() + "' 곡이 등록되었습니다.",
                e -> log.error("곡 등록 실패 artistId={}", artistId, e),
                "곡 등록 중 오류가 발생했습니다.",
                ra);
        return songsRedirect(artistId);
    }

    @PostMapping("/{songId}/edit")
    public String updateSong(@PathVariable Long artistId,
                             @PathVariable Long songId,
                             @Valid @ModelAttribute UpdateSongDto dto,
                             BindingResult bindingResult,
                             RedirectAttributes ra) {
        if (bindingResult.hasErrors()) {
            ra.addFlashAttribute("errorMessage", BindingResultUtils.firstError(bindingResult));
            return songsRedirect(artistId);
        }
        AdminActionUtils.tryAction(
                () -> {
                    songAdminService.updateSong(artistId, songId, dto);
                    adminLogService.log(AdminAction.ARTIST_SONG_UPDATE, "ARTIST", artistId,
                            "songId=" + songId + " " + dto.getTitle().strip());
                },
                "'" + dto.getTitle().strip() + "' 곡이 수정되었습니다.",
                e -> log.error("곡 수정 실패 artistId={} songId={}", artistId, songId, e),
                AdminConstants.MSG_UPDATE_ERROR,
                ra);
        return songsRedirect(artistId);
    }

    @PostMapping("/{songId}/delete")
    public String deleteSong(@PathVariable Long artistId,
                             @PathVariable Long songId,
                             RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    songAdminService.deleteSong(artistId, songId);
                    adminLogService.log(AdminAction.ARTIST_SONG_DELETE, "ARTIST", artistId, "songId=" + songId);
                },
                "곡이 삭제되었습니다.",
                e -> log.error("곡 삭제 실패 artistId={} songId={}", artistId, songId, e),
                AdminConstants.MSG_DELETE_ERROR,
                ra);
        return songsRedirect(artistId);
    }

    @PostMapping("/song-requests/{requestId}/approve")
    public String approveSongRequest(@PathVariable Long artistId,
                                     @PathVariable Long requestId,
                                     @RequestParam(required = false) String youtubeUrl,
                                     RedirectAttributes ra) {
        AdminActionUtils.tryActionWithResult(
                () -> {
                    boolean songSaved = songRequestAdminService.approveAndMaybeSaveSong(requestId, youtubeUrl);
                    adminLogService.log(AdminAction.SONG_REQUEST_APPROVE, "SONG_REQUEST", requestId, null);
                    return songSaved;
                },
                songSaved -> SongApproveMessage.build(songSaved, youtubeUrl),
                e -> log.error("노래 요청 승인 실패 requestId={}", requestId, e),
                "노래 요청 승인에 실패했습니다. 다시 시도해주세요.",
                ra);
        return songsRedirect(artistId);
    }

    @PostMapping("/song-requests/{requestId}/reject")
    public String rejectSongRequest(@PathVariable Long artistId,
                                    @PathVariable Long requestId,
                                    @RequestParam(required = false) String reason,
                                    RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    songRequestAdminService.reject(requestId, reason);
                    adminLogService.log(AdminAction.SONG_REQUEST_REJECT, "SONG_REQUEST", requestId, reason);
                },
                "노래 요청이 거절되었습니다.",
                e -> log.error("노래 요청 거절 실패 requestId={}", requestId, e),
                "노래 요청 거절에 실패했습니다. 다시 시도해주세요.",
                ra);
        return songsRedirect(artistId);
    }

    private static String songsRedirect(Long artistId) {
        return "redirect:/admin/artists/" + artistId + "/songs";
    }
}
