package com.feple.feple_backend.admin.artistcandidate;

import com.feple.feple_backend.admin.support.AdminUrlUtils;
import com.feple.feple_backend.artistcandidate.dto.CandidateListQuery;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateStatus;
import java.util.Arrays;

/**
 * 후보 목록의 쿼리 파라미터. 목록 URL을 바로 열어 확인할 수 있게 한다 — 예: ?minCount=3&status=PENDING.
 * status를 비우면 후보(PENDING)만, ALL이면 모든 상태를 보여준다. ready=true는 "3회 이상만" 체크박스다.
 */
public record CandidateListParams(String status, Integer minCount, Boolean ready, String keyword) {

    public static final String ALL = "ALL";

    /** 화면에 선택돼 보일 상태 값 */
    public String statusValue() {
        if (ALL.equals(status)) return ALL;
        return toStatus() == null ? CandidateStatus.PENDING.name() : toStatus().name();
    }

    /** 검색 결과 안내에 쓰는 상태 이름 */
    public String statusLabel() {
        return ALL.equals(statusValue()) ? "전체" : CandidateStatus.valueOf(statusValue()).getLabel();
    }

    public int minCountValue() {
        int requested = minCount == null || minCount < 0 ? 0 : minCount;
        return Boolean.TRUE.equals(ready) ? Math.max(requested, ArtistCandidate.READY_FESTIVAL_COUNT) : requested;
    }

    public boolean readyOnly() {
        return minCountValue() >= ArtistCandidate.READY_FESTIVAL_COUNT;
    }

    public String keywordValue() {
        return keyword == null ? "" : keyword.strip();
    }

    /** 일괄 작업 뒤 보던 조건 그대로 목록으로 돌아갈 URL */
    String toListUrl() {
        return AdminUrlUtils.listUrl(CandidateRedirects.BASE, "status", status, "minCount", minCount,
                "ready", ready, "keyword", keyword);
    }

    public CandidateListQuery toQuery() {
        CandidateStatus selected = ALL.equals(status) ? null : CandidateStatus.valueOf(statusValue());
        return new CandidateListQuery(selected, minCountValue(), keywordValue());
    }

    // 알 수 없는 값이면 null — 기본값(후보)으로 보여준다
    private CandidateStatus toStatus() {
        return Arrays.stream(CandidateStatus.values()).filter(value -> value.name().equals(status))
                .findFirst().orElse(null);
    }
}
