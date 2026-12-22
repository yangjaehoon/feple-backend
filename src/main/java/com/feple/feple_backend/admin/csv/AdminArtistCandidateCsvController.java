package com.feple.feple_backend.admin.csv;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.admin.account.RequiresAdminPermission;
import com.feple.feple_backend.admin.artistcandidate.CandidateListParams;
import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@PreAuthorize("hasRole('ADMIN')")
@RequiresAdminPermission(value = AdminPermission.ARTISTS, writeOnly = true)
@Controller
@RequestMapping("/admin/export")
@RequiredArgsConstructor
public class AdminArtistCandidateCsvController {

    private final ArtistCandidateCsvExporter artistCandidateCsvExporter;
    private final AdminLogService adminLogService;

    // 목록 화면의 필터(상태·3회 이상만·검색)를 그대로 받는다
    @GetMapping("/artist-candidates.csv")
    @ResponseBody
    public ResponseEntity<byte[]> exportArtistCandidates(@ModelAttribute CandidateListParams params) {
        return CsvExporter.export(adminLogService, AdminAction.EXPORT_ARTIST_CANDIDATES, "ARTIST_CANDIDATE",
                "artist_candidates", () -> artistCandidateCsvExporter.buildCsv(params.toQuery()));
    }
}
