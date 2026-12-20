package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** 페스티벌 기본 정보와 라인업·타임테이블의 출처·검수 상태 저장 */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.FESTIVALS)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/festivals/{festivalId}/review")
public class FestivalReviewAdminController {

    private final AdminReviewService adminReviewService;
    private final AdminLogService adminLogService;

    @PostMapping
    public String saveReview(@PathVariable Long festivalId,
                             @ModelAttribute FestivalReviewForm form,
                             RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    form.info().validate();
                    form.lineup().validate();
                    adminReviewService.saveReview(AdminReviewTarget.FESTIVAL, festivalId, form.info());
                    adminReviewService.saveReview(AdminReviewTarget.LINEUP, festivalId, form.lineup());
                    adminLogService.log(AdminAction.REVIEW_UPDATE, "FESTIVAL", festivalId, null);
                },
                "출처·검수 정보가 저장되었습니다.",
                e -> log.error("검수 정보 저장 실패: festivalId={}", festivalId, e),
                "검수 정보 저장 중 오류가 발생했습니다.",
                ra);
        return AdminFestivalRedirects.review(festivalId);
    }
}
