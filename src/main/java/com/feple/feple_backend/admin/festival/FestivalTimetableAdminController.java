package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import com.feple.feple_backend.admin.support.BindingResultUtils;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.service.TimetableBulkService;
import com.feple.feple_backend.timetable.service.TimetableService;
import jakarta.validation.Valid;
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

    private final TimetableService timetableService;
    private final TimetableBulkService timetableBulkService;
    private final AdminLogService adminLogService;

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
                                               @RequestParam(defaultValue = "") String timetableText,
                                               @RequestParam(required = false) String sourceUrl,
                                               @RequestParam(defaultValue = "false") boolean createMissingStages,
                                               RedirectAttributes ra) {
        AdminActionUtils.tryBulkAction(
                () -> {
                    BulkResult result = timetableBulkService.addEntries(festivalId,
                            new TimetableBulkService.BulkInput(timetableText, sourceUrl, createMissingStages));
                    adminLogService.log(AdminAction.FESTIVAL_TIMETABLE_ADD, "FESTIVAL", festivalId,
                            "일괄 입력 " + result.getSummary());
                    return result;
                },
                e -> log.error("타임테이블 일괄 입력 실패: festivalId={}", festivalId, e),
                "타임테이블 일괄 입력 중 오류가 발생했습니다.",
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
