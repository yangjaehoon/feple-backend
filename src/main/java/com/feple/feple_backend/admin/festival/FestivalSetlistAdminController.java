package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.BulkInputRequest;
import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.admin.support.BulkInputTask;
import com.feple.feple_backend.artist.song.service.SetlistBulkService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 페스티벌 상세의 셋리스트 일괄 입력. 아티스트별 셋리스트 편집(ArtistSetlistAdminController)과 같은 데이터를
 * 바꾸므로, 화면은 페스티벌 쪽이어도 요구 권한은 ARTISTS로 맞춘다.
 */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.ARTISTS)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/festivals/{festivalId}/setlist")
public class FestivalSetlistAdminController {

    // 화면의 "셋리스트 한 번에 입력" 폼 id(detail-setlist-fragment.html)
    static final String BULK_INPUT_FORM_ID = "setlist-bulk-form";

    private final SetlistBulkService setlistBulkService;
    private final AdminLogService adminLogService;
    private final BulkInputRunner bulkInputRunner;

    @PostMapping("/bulk")
    public String addSetlistInBulk(@PathVariable Long festivalId,
                                   @RequestParam(defaultValue = "") String setlistText,
                                   @RequestParam(required = false) String sourceUrl,
                                   HttpServletRequest request,
                                   RedirectAttributes ra) {
        bulkInputRunner.run(BulkInputRequest.from(request, BULK_INPUT_FORM_ID, "setlistText"),
                BulkInputTask.of(() -> setlistBulkService.addSongs(festivalId, setlistText, sourceUrl),
                                e -> log.error("셋리스트 일괄 입력 실패: festivalId={}", festivalId, e),
                                "셋리스트 일괄 입력 중 오류가 발생했습니다.")
                        .whenSaved(result -> adminLogService.log(AdminAction.ARTIST_SETLIST_SAVE, "FESTIVAL",
                                festivalId, "일괄 입력 " + result.getSummary()))
                        .checkedBy("이 페스티벌의 셋리스트 곡 수", () -> setlistBulkService.countSongsInFestival(festivalId)),
                ra);
        return AdminFestivalRedirects.setlist(festivalId);
    }
}
