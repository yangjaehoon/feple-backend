package com.feple.feple_backend.admin.review;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import java.util.Map;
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
 * 검수 모아 보기 — 페스티벌 정보·라인업. 고른 항목의 상태를 한꺼번에 바꾼다.
 * 셋리스트·아티스트는 아티스트 권한이 필요해 아티스트 쪽 화면(ArtistReviewAdminController)에서 다룬다.
 */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.FESTIVALS)
@Controller
@RequiredArgsConstructor
@RequestMapping(ReviewQueuePage.FESTIVAL_QUEUE)
public class AdminReviewController {

    /** 이 화면에서 다루는 종류(탭 순서) */
    static final List<AdminReviewTarget> TARGETS = List.of(AdminReviewTarget.FESTIVAL, AdminReviewTarget.LINEUP);

    private final AdminReviewQueueService adminReviewQueueService;
    private final ReviewBulkUpdater reviewBulkUpdater;
    private final ReviewQueuePage reviewQueuePage;

    @GetMapping
    public String queue(@RequestParam(required = false) AdminReviewTarget target,
                        @RequestParam(required = false) AdminReviewStatus status,
                        @RequestParam(defaultValue = "0") int page,
                        Authentication auth, Model model) {
        AdminReviewStatus shownStatus = status != null ? status : AdminReviewStatus.NEEDS_REVIEW;
        if (target == AdminReviewTarget.ARTIST) return "redirect:/admin/artists?gap=NEEDS_REVIEW";
        if (target == AdminReviewTarget.SETLIST) return ReviewQueuePage.redirectTo(target, shownStatus);
        AdminReviewTarget shownTarget = target != null ? target : firstWithItems(shownStatus);
        return reviewQueuePage.render(new ReviewQueuePage.Request(shownTarget, shownStatus, page), auth, model);
    }

    // 탭을 고르지 않았으면 항목이 있는 첫 종류를 보여준다
    private AdminReviewTarget firstWithItems(AdminReviewStatus status) {
        Map<AdminReviewTarget, Long> counts = adminReviewQueueService.countByTarget(status);
        return TARGETS.stream().filter(target -> counts.get(target) > 0).findFirst().orElse(TARGETS.get(0));
    }

    @PostMapping("/bulk")
    public String changeStatus(@RequestParam AdminReviewTarget target,
                               @RequestParam(required = false) AdminReviewStatus status,
                               @ModelAttribute ReviewBulkForm form, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    if (!TARGETS.contains(target)) {
                        throw new InvalidRequestException("이 화면에서는 바꿀 수 없는 항목입니다.");
                    }
                    reviewBulkUpdater.apply(target, form, ra);
                },
                null,
                e -> log.error("검수 상태 일괄 변경 실패: target={}", target, e),
                "검수 상태를 바꾸는 중 오류가 발생했습니다.",
                ra);
        return ReviewQueuePage.redirectTo(target, status);
    }
}
