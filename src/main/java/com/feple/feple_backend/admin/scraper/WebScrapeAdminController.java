package com.feple.feple_backend.admin.scraper;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.festival.FestivalEntryWarningService;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.AdminErrorResponses;
import com.feple.feple_backend.festival.dto.FestivalRequestDto;
import com.feple.feple_backend.festival.service.FestivalAdminService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/** 크롤 대시보드의 웹 스크래핑(URL로 페스티벌 정보 자동 추출) 기능 전담 컨트롤러. */
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(AdminPermission.CRAWL)
@Controller
@RequiredArgsConstructor
@RequestMapping("/admin/crawl")
public class WebScrapeAdminController {

    private final WebScraperService webScraperService;
    private final FestivalAdminService festivalAdminService;
    private final FestivalEntryWarningService festivalEntryWarningService;
    private final AdminLogService adminLogService;

    @PostMapping("/scrape")
    @ResponseBody
    public ResponseEntity<?> scrape(@RequestBody Map<String, String> body) {
        String url    = body.get("url");
        String source = body.getOrDefault("source", "direct");
        if (url == null || url.isBlank()) {
            return AdminErrorResponses.badRequest("URL을 입력해주세요.");
        }
        try {
            ScrapedFestivalDto result = webScraperService.scrape(url.trim(), source);
            return ResponseEntity.ok(result);
        } catch (InvalidRequestException e) {
            return AdminErrorResponses.badRequest(e.getMessage());
        } catch (Exception e) {
            log.error("스크래핑 실패: {}", url, e);
            return AdminErrorResponses.serverError("페이지를 가져오는데 실패했습니다. URL을 확인하거나 직접 입력해주세요.");
        }
    }

    @PostMapping("/scrape/apply")
    @ResponseBody
    public ResponseEntity<?> applyScrape(@RequestBody ScraperApplyRequestDto req) {
        String validationError = validate(req);
        if (validationError != null) return AdminErrorResponses.badRequest(validationError);
        try {
            FestivalRequestDto dto = ScrapedFestivalMapper.toFestivalRequestDto(req);
            // 일반 등록 화면과 같은 저장 전 확인 — 같은 페이지를 두 번 크롤링하거나 이미 손으로 넣은 페스티벌을
            // 다시 등록하면 앱에 같은 페스티벌이 두 개 생긴다. 화면이 내용을 보여 주고 확인을 받아 다시 보낸다.
            if (!req.confirmWarnings()) {
                List<String> warnings = festivalEntryWarningService.warningsFor(dto, null);
                if (!warnings.isEmpty()) return ResponseEntity.ok(Map.of("warnings", warnings));
            }
            Long festivalId = festivalAdminService.createFestival(dto);
            adminLogService.log(AdminAction.FESTIVAL_SCRAPE_CREATE, "FESTIVAL", festivalId, req.title());
            return ResponseEntity.ok(Map.of("festivalId", festivalId));
        } catch (InvalidRequestException e) {
            return AdminErrorResponses.badRequest(e.getMessage());
        } catch (Exception e) {
            log.error("스크래핑 결과 페스티벌 등록 실패", e);
            return AdminErrorResponses.serverError("페스티벌 등록에 실패했습니다.");
        }
    }

    private static String validate(ScraperApplyRequestDto req) {
        if (req.title() == null || req.title().isBlank())
            return "제목을 입력해주세요.";
        if (req.startDate() == null || req.startDate().isBlank()
                || req.endDate() == null || req.endDate().isBlank())
            return "시작일과 종료일을 입력해주세요.";
        try {
            LocalDate.parse(req.startDate());
            LocalDate.parse(req.endDate());
        } catch (DateTimeParseException e) {
            return "날짜 형식이 올바르지 않습니다. (yyyy-MM-dd)";
        }
        return null;
    }
}
