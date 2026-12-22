package com.feple.feple_backend.admin.review;

import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 목록에서 고른 대상의 검수 상태를 바꾸고 감사 로그와 결과 메시지를 남긴다. 세 화면(페스티벌 정보·라인업,
 * 셋리스트, 아티스트 목록)의 일괄 변경이 같은 순서로 처리되게 한곳에 둔다.
 */
@Component
@RequiredArgsConstructor
public class ReviewBulkUpdater {

    private final AdminReviewService adminReviewService;
    private final AdminLogService adminLogService;

    public void apply(AdminReviewTarget target, ReviewBulkForm form, RedirectAttributes ra) {
        if (form.getAction() == null) {
            throw new InvalidRequestException("바꿀 검수 상태를 선택해주세요.");
        }
        int changed = adminReviewService.changeStatus(target, form.getIds(), form.getAction().toStatus());
        adminLogService.log(AdminAction.REVIEW_BULK_UPDATE, target.name(), null,
                form.getAction().name() + " " + changed + "건 ids=" + form.getIds());
        ra.addFlashAttribute("successMessage", form.successMessage(changed));
    }
}
