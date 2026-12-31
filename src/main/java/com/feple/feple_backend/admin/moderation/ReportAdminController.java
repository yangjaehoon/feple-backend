package com.feple.feple_backend.admin.moderation;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.service.PhotoPresignedUrlProvider;
import com.feple.feple_backend.admin.service.ReportAdminService;
import com.feple.feple_backend.admin.service.ReportSearchParams;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.AdminConstants;
import com.feple.feple_backend.global.ReportTypes;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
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
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.REPORTS)
@Controller
@RequestMapping("/admin/reports")
public class ReportAdminController {

    private final Map<String, ReportAdminService<?>> handlers;
    private final AdminLogService adminLogService;

    public ReportAdminController(List<ReportAdminService<?>> services, AdminLogService adminLogService) {
        this.adminLogService = adminLogService;
        this.handlers = services.stream()
                .collect(Collectors.toMap(ReportAdminService::getReportType, s -> s));
    }

    @GetMapping
    public String list(@ModelAttribute ReportFilter filter, Model model, RedirectAttributes ra) {
        return AdminActionUtils.tryRender(
                () -> populateListModel(filter, model),
                "admin/moderation/reports",
                e -> log.error("신고 목록 조회 실패 type={}", filter.type(), e),
                "신고 목록을 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/reports",
                ra);
    }

    private void populateListModel(ReportFilter filter, Model model) {
        ReportAdminService<?> handler = resolveHandler(filter.type());
        Page<?> reports = handler.searchReportsForAdmin(
                new ReportSearchParams(filter.page(), AdminConstants.LIST_PAGE_SIZE, filter.status(), filter.keyword()));
        addReportListModel(model, filter, handler, reports, pendingCountByType());
    }

    // 타입별 pendingCount를 한 번씩만 조회해 map으로 만든다 — 현재 타입 카운트도 여기서 꺼내 쓰므로
    // handler.getPendingCount()를 또 호출하지 않는다.
    private Map<String, Long> pendingCountByType() {
        return handlers.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getPendingCount()));
    }

    private static void addReportListModel(Model model, ReportFilter filter, ReportAdminService<?> handler,
                                           Page<?> reports, Map<String, Long> pendingCounts) {
        model.addAttribute("reports", reports);
        model.addAttribute("pendingCount", pendingCounts.get(handler.getReportType()));
        model.addAttribute("totalCount", handler.getTotalCount());
        model.addAttribute("status",  filter.status());
        model.addAttribute("type",    filter.type());
        model.addAttribute("keyword", filter.keyword());
        model.addAttribute("authorReportCounts", reports.isEmpty() ? Map.of() : buildCounts(handler, reports));
        model.addAttribute("photoUrls", handler instanceof PhotoPresignedUrlProvider provider
                ? provider.buildPhotoPresignedUrls(reports) : Map.of());
        // 각 타입 대기 건수를 사이드바 배지용으로 개별 노출 (postPendingCount, commentPendingCount, ...)
        pendingCounts.forEach((type, count) -> model.addAttribute(type + "PendingCount", count));
    }

    @PostMapping("/{id}/delete")
    public String deleteContent(@PathVariable Long id,
                                @ModelAttribute ReportFilter filter,
                                RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    resolveHandler(filter.type()).deleteContentAndResolve(id);
                    adminLogService.log(AdminAction.REPORT_DELETE, "REPORT", id, filter.type());
                },
                "콘텐츠를 삭제하고 신고를 처리했습니다.",
                e -> log.error("신고 콘텐츠 삭제 실패 id={} type={}", id, filter.type(), e),
                "삭제 처리 중 오류가 발생했습니다.",
                ra);
        return redirectReports(filter);
    }

    @PostMapping("/{id}/dismiss")
    public String dismiss(@PathVariable Long id,
                          @ModelAttribute ReportFilter filter,
                          RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    resolveHandler(filter.type()).dismissReport(id);
                    adminLogService.log(AdminAction.REPORT_DISMISS, "REPORT", id, filter.type());
                },
                "신고를 기각했습니다.",
                e -> log.error("신고 기각 실패 id={} type={}", id, filter.type(), e),
                "기각 처리 중 오류가 발생했습니다.",
                ra);
        return redirectReports(filter);
    }

    @PostMapping("/bulk-dismiss")
    public String bulkDismiss(@RequestParam(required = false) List<Long> ids,
                              @ModelAttribute ReportFilter filter,
                              RedirectAttributes ra) {
        String invalidSelection = AdminActionUtils.requireValidSelection(ids, redirectReports(filter), ra);
        if (invalidSelection != null) return invalidSelection;
        AdminActionUtils.tryAction(
                () -> {
                    resolveHandler(filter.type()).bulkDismiss(ids);
                    adminLogService.log(AdminAction.REPORT_BULK_DISMISS, "REPORT", null,
                            filter.type() + " 기각 " + AdminActionUtils.describeIds(ids));
                },
                ids.size() + "건을 일괄 기각했습니다.",
                e -> log.error("신고 일괄 기각 실패 type={} ids={}", filter.type(), ids, e),
                "일괄 기각 처리 중 오류가 발생했습니다.",
                ra);
        return redirectReports(filter);
    }

    @PostMapping("/bulk-delete")
    public String bulkDelete(@RequestParam(required = false) List<Long> ids,
                             @ModelAttribute ReportFilter filter,
                             RedirectAttributes ra) {
        String invalidSelection = AdminActionUtils.requireValidSelection(ids, redirectReports(filter), ra);
        if (invalidSelection != null) return invalidSelection;
        AdminActionUtils.tryActionWithResult(
                () -> {
                    int done = deleteEach(resolveHandler(filter.type()), ids);
                    adminLogService.log(AdminAction.REPORT_BULK_DELETE, "REPORT", null,
                            filter.type() + " 삭제 " + done + "/" + AdminActionUtils.describeIds(ids));
                    return done;
                },
                done -> done == ids.size()
                        ? ids.size() + "건의 콘텐츠를 삭제하고 신고를 처리했습니다."
                        : done + "/" + ids.size() + "건 처리 완료 (일부 실패)",
                e -> log.error("신고 일괄 삭제 실패 type={} ids={}", filter.type(), ids, e),
                AdminConstants.MSG_BULK_DELETE_ERROR,
                ra);
        return redirectReports(filter);
    }

    // 건마다 서비스 프록시를 거쳐 불러 각자 트랜잭션으로 커밋한다. 서비스 안의 기본 메서드가 자기 메서드를 부르던
    // 때는 @Transactional이 적용되지 않아 신고 상태 변경이 저장되지 않았고(게시글·회원), 같은 글의 신고 여러 건이
    // 글을 여러 번 지워 작성자 알림·포인트 차감이 겹쳤으며, 트랜잭션이 필요한 삭제 쿼리는 실패했다(사진).
    // 한 건이 실패해도 앞서 처리한 건은 유지된다.
    private static int deleteEach(ReportAdminService<?> handler, List<Long> ids) {
        int done = 0;
        for (Long id : ids) {
            try {
                handler.deleteContentAndResolve(id);
                done++;
            } catch (Exception e) {
                log.warn("신고 일괄 삭제 중 한 건 실패 id={} type={}", id, handler.getReportType(), e);
            }
        }
        return done;
    }

    // 등록되지 않은 type을 post 핸들러로 조용히 폴백하면 삭제/기각 등 쓰기 작업이 엉뚱한
    // 신고 테이블의 id를 대상으로 실행될 수 있어(오타·구버전 폼·수동 조작 등), 명시적으로 거부한다.
    private ReportAdminService<?> resolveHandler(String type) {
        ReportAdminService<?> handler = handlers.get(type);
        if (handler == null) {
            throw new InvalidRequestException("지원하지 않는 신고 유형입니다: " + type);
        }
        return handler;
    }

    @SuppressWarnings("unchecked")
    private static <T> Map<Long, Long> buildCounts(ReportAdminService<T> handler, Page<?> reports) {
        return handler.buildAuthorReportCounts((Page<T>) reports);
    }

    private String redirectReports(ReportFilter filter) {
        String safeType   = handlers.containsKey(filter.type()) ? filter.type() : ReportTypes.POST;
        String safeStatus = AdminConstants.STATUS_PENDING.equals(filter.status()) ? AdminConstants.STATUS_PENDING : AdminConstants.STATUS_ALL;
        // 처리 후 총 건수 기준으로 유효 페이지 범위를 재계산해 빈 페이지 착지를 방지
        // keyword 검색 시에는 전체 카운트가 필터 결과를 반영하지 않으므로 조정 생략
        int safePage = filter.page();
        if (filter.keyword().isBlank()) {
            ReportAdminService<?> handler = handlers.get(safeType);
            long newTotal = AdminConstants.STATUS_PENDING.equals(safeStatus)
                    ? handler.getPendingCount()
                    : handler.getTotalCount();
            safePage = AdminActionUtils.clampToLastPage(newTotal, filter.page());
        }
        return AdminActionUtils.toRedirect(
                UriComponentsBuilder.fromPath("/admin/reports")
                        .queryParam("type", safeType)
                        .queryParam("status", safeStatus)
                        .queryParam("page", safePage),
                filter.keyword());
    }
}
