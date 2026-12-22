package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.support.AdminPages;
import com.feple.feple_backend.global.KoreaClock;
import com.feple.feple_backend.timetable.dto.EstimatedEndEntry;
import com.feple.feple_backend.timetable.service.TimetableService;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 종료 시간을 몰라 기본 공연 시간으로 계산해 둔("종료 추정") 공연을 페스티벌을 가리지 않고 모아 본다.
 * 공식 종료 시간을 찾아 수정하면 목록에서 빠진다.
 */
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.FESTIVALS)
@Controller
@RequiredArgsConstructor
@RequestMapping(TimetableEstimateAdminController.LIST_URL)
public class TimetableEstimateAdminController {

    static final String LIST_URL = "/admin/timetable-estimates";
    static final String VIEW = "admin/festival/timetable-estimates";
    static final int PAGE_SIZE = 100;
    private static final String INCLUDE_ENDED_PARAM = "includeEnded=true";

    private final TimetableService timetableService;
    private final KoreaClock koreaClock;

    // 기본은 끝나지 않은 페스티벌만 — 끝난 페스티벌은 고쳐도 앱 이용자에게 쓸모가 적다
    @GetMapping
    public String list(@RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "false") boolean includeEnded,
                       Model model) {
        LocalDate today = koreaClock.today();
        List<EstimatedEndEntry> all = timetableService.getEstimatedEntries();
        List<EstimatedEndEntry> notEnded = all.stream().filter(entry -> !entry.isFestivalEndedBefore(today)).toList();
        model.addAttribute("estimatesPage", AdminPages.slice(includeEnded ? all : notEnded, page, PAGE_SIZE));
        model.addAttribute("includeEnded", includeEnded);
        model.addAttribute("endedCount", all.size() - notEnded.size());
        model.addAttribute("listUrl", LIST_URL);
        model.addAttribute("pageParams", includeEnded ? INCLUDE_ENDED_PARAM : "");
        return VIEW;
    }
}
