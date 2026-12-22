package com.feple.feple_backend.admin.review;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.AdminPermissionLevel;
import com.feple.feple_backend.admin.support.AdminPages;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 검수 모아 보기 화면을 그린다. 페스티벌 정보·라인업은 페스티벌 권한(/admin/reviews), 셋리스트는 아티스트 권한
 * (/admin/artists/reviews/setlists)으로 열리는 화면이 같은 템플릿을 쓴다. 탭은 그 관리자가 열 수 있는 종류만 보인다.
 */
@Component
@RequiredArgsConstructor
public class ReviewQueuePage {

    public static final String VIEW = "admin/review/queue";
    static final String FESTIVAL_QUEUE = "/admin/reviews";
    public static final String SETLIST_QUEUE = "/admin/artists/reviews/setlists";
    private static final String ARTIST_QUEUE = "/admin/artists?gap=NEEDS_REVIEW";
    // 한 페이지 건수. 전체 선택해도 일괄 변경 한도(BULK_MAX) 안에 든다.
    static final int PAGE_SIZE = 100;

    private final AdminReviewQueueService adminReviewQueueService;

    /** 화면 요청. page는 0부터. */
    public record Request(AdminReviewTarget target, AdminReviewStatus status, int page) {}

    public String render(Request request, Authentication auth, Model model) {
        Map<AdminReviewTarget, Long> counts = adminReviewQueueService.countByTarget(request.status());
        String queueUrl = queueUrl(request.target());
        model.addAttribute("target", request.target());
        model.addAttribute("selectedStatus", request.status());
        model.addAttribute("tabs", tabs(request, counts, auth));
        model.addAttribute("queueUrl", queueUrl);
        model.addAttribute("bulkUrl", queueUrl + "/bulk");
        model.addAttribute("reviewItemsPage", AdminPages.slice(
                adminReviewQueueService.getItems(request.target(), request.status()), request.page(), PAGE_SIZE));
        model.addAttribute("pageParams", "target=" + request.target().name() + "&status=" + request.status().name());
        model.addAttribute("allStatuses", AdminReviewStatus.values());
        model.addAttribute("bulkActions", ReviewBulkAction.values());
        return VIEW;
    }

    /** 일괄 변경 후 돌아갈 화면 */
    public static String redirectTo(AdminReviewTarget target, AdminReviewStatus status) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(queueUrl(target));
        if (target != AdminReviewTarget.SETLIST) builder.queryParam("target", target);
        if (status != null) builder.queryParam("status", status);
        return "redirect:" + builder.build().toUriString();
    }

    private static String queueUrl(AdminReviewTarget target) {
        return target == AdminReviewTarget.SETLIST ? SETLIST_QUEUE : FESTIVAL_QUEUE;
    }

    private static List<ReviewQueueTab> tabs(Request request, Map<AdminReviewTarget, Long> counts, Authentication auth) {
        boolean festivals = canRead(auth, AdminPermission.FESTIVALS);
        boolean artists = canRead(auth, AdminPermission.ARTISTS);
        String status = request.status().name();
        List<ReviewQueueTab> tabs = new ArrayList<>();
        for (AdminReviewTarget target : List.of(AdminReviewTarget.FESTIVAL, AdminReviewTarget.LINEUP)) {
            if (festivals) {
                tabs.add(new ReviewQueueTab(target.getLabel(), counts.get(target),
                        FESTIVAL_QUEUE + "?target=" + target.name() + "&status=" + status,
                        request.target() == target, false));
            }
        }
        if (artists) {
            tabs.add(new ReviewQueueTab(AdminReviewTarget.SETLIST.getLabel(), counts.get(AdminReviewTarget.SETLIST),
                    SETLIST_QUEUE + "?status=" + status, request.target() == AdminReviewTarget.SETLIST, false));
            // 아티스트 목록에는 "검수 필요" 필터만 있다
            if (request.status() == AdminReviewStatus.NEEDS_REVIEW) {
                tabs.add(new ReviewQueueTab(AdminReviewTarget.ARTIST.getLabel(), counts.get(AdminReviewTarget.ARTIST),
                        ARTIST_QUEUE, false, true));
            }
        }
        return tabs;
    }

    private static boolean canRead(Authentication auth, AdminPermission permission) {
        return auth != null && auth.getAuthorities()
                .contains(new SimpleGrantedAuthority(permission.authority(AdminPermissionLevel.READ)));
    }
}
