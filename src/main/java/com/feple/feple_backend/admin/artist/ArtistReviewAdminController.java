package com.feple.feple_backend.admin.artist;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.review.AdminReviewStatus;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.review.ReviewBulkForm;
import com.feple.feple_backend.admin.review.ReviewBulkUpdater;
import com.feple.feple_backend.admin.review.ReviewQueuePage;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 아티스트 권한으로 다루는 검수: 아티스트 목록에서 고른 아티스트의 검수 상태 일괄 변경, 셋리스트 검수 모아 보기.
 * 셋리스트 화면이 아티스트 권한으로 열리므로 그 검수 상태도 아티스트 권한으로만 바꾼다.
 */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.ARTISTS)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/artists/reviews")
public class ArtistReviewAdminController {

    private final ReviewBulkUpdater reviewBulkUpdater;
    private final ReviewQueuePage reviewQueuePage;

    // 바꾼 뒤 보던 목록(필터·페이지)으로 돌아간다. 필터에서 빠져 페이지가 줄면 목록이 마지막 페이지를 보여준다.
    @PostMapping("/bulk")
    public String changeStatus(@ModelAttribute ReviewBulkForm form, @ModelAttribute ArtistListParams params,
                               RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> reviewBulkUpdater.apply(AdminReviewTarget.ARTIST, form, ra),
                null,
                e -> log.error("아티스트 검수 상태 일괄 변경 실패", e),
                "검수 상태를 바꾸는 중 오류가 발생했습니다.",
                ra);
        return "redirect:" + params.toListUrl();
    }

    @GetMapping("/setlists")
    public String setlistQueue(@RequestParam(required = false) AdminReviewStatus status,
                               @RequestParam(defaultValue = "0") int page,
                               Authentication auth, Model model) {
        AdminReviewStatus shownStatus = status != null ? status : AdminReviewStatus.NEEDS_REVIEW;
        return reviewQueuePage.render(
                new ReviewQueuePage.Request(AdminReviewTarget.SETLIST, shownStatus, page), auth, model);
    }

    @PostMapping("/setlists/bulk")
    public String changeSetlistStatus(@RequestParam(required = false) AdminReviewStatus status,
                                      @ModelAttribute ReviewBulkForm form, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> reviewBulkUpdater.apply(AdminReviewTarget.SETLIST, form, ra),
                null,
                e -> log.error("셋리스트 검수 상태 일괄 변경 실패", e),
                "검수 상태를 바꾸는 중 오류가 발생했습니다.",
                ra);
        return ReviewQueuePage.redirectTo(AdminReviewTarget.SETLIST, status);
    }
}
