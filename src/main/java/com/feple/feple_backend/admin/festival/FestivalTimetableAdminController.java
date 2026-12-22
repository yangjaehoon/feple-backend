package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.AdminConstants;
import com.feple.feple_backend.admin.support.BindingResultUtils;
import com.feple.feple_backend.admin.support.BulkInputRequest;
import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.admin.support.BulkInputTask;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.dto.TimetableInputBatch;
import com.feple.feple_backend.timetable.service.TimetableBulkService;
import com.feple.feple_backend.timetable.service.TimetableService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.FESTIVALS)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/festivals/{festivalId}/timetable")
public class FestivalTimetableAdminController {

    static final int BULK_DELETE_MAX = 500;
    // 화면의 "타임테이블 한 번에 입력" 폼 id(detail-timetable-fragment.html)
    static final String BULK_INPUT_FORM_ID = "timetable-bulk-input-form";

    private final TimetableService timetableService;
    private final TimetableBulkService timetableBulkService;
    private final AdminLogService adminLogService;
    private final BulkInputRunner bulkInputRunner;

    @PostMapping
    public String createTimetableEntry(@PathVariable Long festivalId,
                                       @Valid @ModelAttribute TimetableEntryRequestDto req,
                                       BindingResult bindingResult,
                                       RedirectAttributes ra) {
        if (bindingResult.hasErrors()) {
            ra.addFlashAttribute("errorMessage", BindingResultUtils.firstError(bindingResult));
            return AdminFestivalRedirects.timetable(festivalId);
        }
        AdminActionUtils.tryAction(
                () -> {
                    timetableService.createEntry(festivalId, req);
                    adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_ADD, "FESTIVAL", festivalId, req.getArtistName());
                },
                "타임테이블 항목이 추가되었습니다.",
                e -> log.error("타임테이블 항목 추가 실패: festivalId={}", festivalId, e),
                "항목 추가 중 오류가 발생했습니다.",
                ra);
        return AdminFestivalRedirects.timetable(festivalId);
    }

    @PostMapping("/bulk")
    public String createTimetableEntriesInBulk(@PathVariable Long festivalId,
                                               @ModelAttribute TimetableBulkForm form,
                                               HttpServletRequest request,
                                               RedirectAttributes ra) {
        bulkInputRunner.run(BulkInputRequest.from(request, BULK_INPUT_FORM_ID, "timetableText"),
                BulkInputTask.of(() -> timetableBulkService.addEntries(festivalId, form.toInput()),
                                e -> log.error("타임테이블 일괄 입력 실패: festivalId={}", festivalId, e),
                                "타임테이블 일괄 입력 중 오류가 발생했습니다.")
                        .whenSaved(result -> adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_ADD, "FESTIVAL",
                                festivalId, "일괄 입력 " + result.getSummary()))
                        .checkedBy("타임테이블 공연과 후보 출연 기록 수", () -> timetableBulkService.countEntries(festivalId)),
                ra);
        return AdminFestivalRedirects.timetable(festivalId);
    }

    // 목록에서 고른 공연을 한꺼번에 지운다
    @PostMapping("/bulk-delete")
    public String deleteTimetableEntriesInBulk(@PathVariable Long festivalId,
                                               @RequestParam(name = "entryIds", required = false) List<Long> entryIds,
                                               RedirectAttributes ra) {
        String redirect = AdminFestivalRedirects.timetable(festivalId);
        // 페스티벌 한 곳의 공연을 전부 골라도 되도록 공통 상한(BULK_ACTION_MAX_IDS) 대신 넉넉한 상한을 쓴다
        if (entryIds == null || entryIds.isEmpty()) {
            ra.addFlashAttribute("errorMessage", AdminConstants.MSG_EMPTY_SELECTION);
            return redirect;
        }
        if (entryIds.size() > BULK_DELETE_MAX) {
            ra.addFlashAttribute("errorMessage", "한 번에 " + BULK_DELETE_MAX + "개까지 지울 수 있습니다.");
            return redirect;
        }
        AdminActionUtils.tryActionWithResult(
                () -> {
                    int deleted = timetableService.deleteEntries(festivalId, entryIds);
                    adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_DELETE, "FESTIVAL", festivalId,
                            "일괄 삭제 " + deleted + "건 (선택 " + entryIds.size() + "건)");
                    return deleted;
                },
                deleted -> "선택한 " + entryIds.size() + "개 중 " + deleted + "개 공연을 삭제했습니다.",
                e -> log.error("타임테이블 일괄 삭제 실패: festivalId={}", festivalId, e),
                "타임테이블 일괄 삭제에 실패했습니다.",
                ra);
        return redirect;
    }

    // "한 번에 입력" 한 건으로 저장한 공연을 통째로 지운다(잘못 넣은 입력 되돌리기)
    @PostMapping("/input-batches/delete")
    public String deleteTimetableInputBatch(@PathVariable Long festivalId,
                                            @RequestParam(name = "inputAt", required = false) String inputAt,
                                            RedirectAttributes ra) {
        AdminActionUtils.tryActionWithResult(
                () -> {
                    int deleted = timetableService.deleteInputBatch(festivalId, TimetableInputBatch.parseValue(inputAt));
                    adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_DELETE, "FESTIVAL", festivalId,
                            "입력 건 취소 " + inputAt + " " + deleted + "건");
                    return deleted;
                },
                deleted -> deleted == 0 ? "이미 지워져 남은 공연이 없습니다."
                        : "그 입력 건으로 저장한 공연 " + deleted + "개를 삭제했습니다.",
                e -> log.error("타임테이블 입력 건 취소 실패: festivalId={}", festivalId, e),
                "입력 건 취소에 실패했습니다.",
                ra);
        return AdminFestivalRedirects.timetable(festivalId);
    }

    @PostMapping("/{entryId}/update")
    public String updateTimetableEntry(@PathVariable Long festivalId,
                                       @PathVariable Long entryId,
                                       @Valid @ModelAttribute TimetableEntryRequestDto req,
                                       BindingResult bindingResult,
                                       RedirectAttributes ra) {
        if (bindingResult.hasErrors()) {
            ra.addFlashAttribute("errorMessage", BindingResultUtils.firstError(bindingResult));
            return AdminFestivalRedirects.timetable(festivalId);
        }
        AdminActionUtils.tryAction(
                () -> {
                    timetableService.updateEntry(festivalId, entryId, req);
                    adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_UPDATE, "FESTIVAL", festivalId, "entryId=" + entryId);
                },
                "타임테이블 항목이 수정되었습니다.",
                e -> log.error("타임테이블 항목 수정 실패: festivalId={}, entryId={}", festivalId, entryId, e),
                "항목 수정 중 오류가 발생했습니다.",
                ra);
        return AdminFestivalRedirects.timetable(festivalId);
    }

    @PostMapping("/{entryId}/delete")
    public String deleteTimetableEntry(@PathVariable Long festivalId,
                                       @PathVariable Long entryId,
                                       RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    timetableService.deleteEntry(festivalId, entryId);
                    adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_DELETE, "FESTIVAL", festivalId, "entryId=" + entryId);
                },
                "항목이 삭제되었습니다.",
                e -> log.error("타임테이블 항목 삭제 실패: festivalId={}, entryId={}", festivalId, entryId, e),
                "항목 삭제에 실패했습니다.",
                ra);
        return AdminFestivalRedirects.timetable(festivalId);
    }
}
