package com.feple.feple_backend.admin.review;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReviewService {

    private final AdminReviewRepository adminReviewRepository;

    public AdminReviewDto getReview(AdminReviewTarget target, Long targetId) {
        return adminReviewRepository.findByTargetTypeAndTargetId(target, targetId)
                .map(AdminReviewDto::from).orElse(AdminReviewDto.EMPTY);
    }

    /** targetId → 검수 정보. 입력된 적 없는 대상은 맵에 없다. */
    public Map<Long, AdminReviewDto> getReviews(AdminReviewTarget target, Collection<Long> targetIds) {
        if (targetIds.isEmpty()) return Map.of();
        return adminReviewRepository.findByTargetTypeAndTargetIdIn(target, targetIds).stream()
                .collect(Collectors.toMap(AdminReview::getTargetId, AdminReviewDto::from));
    }

    public Set<Long> findTargetIdsNeedingReview(AdminReviewTarget target) {
        return adminReviewRepository.findTargetIds(target, AdminReviewStatus.NEEDS_REVIEW);
    }

    /** 모든 값을 비워 저장하면 검수 정보를 지운다. */
    @Transactional
    public void saveReview(AdminReviewTarget target, Long targetId, AdminReviewDto input) {
        input.validate();
        AdminReview review = adminReviewRepository.findByTargetTypeAndTargetId(target, targetId)
                .orElseGet(() -> new AdminReview(target, targetId));
        if (!input.isEmpty()) {
            review.update(input);
            adminReviewRepository.save(review);
        } else if (review.getId() != null) {
            adminReviewRepository.delete(review);
        }
    }

    /**
     * 일괄 입력한 내용을 "검수 필요"로 표시한다. 메모와, 새 출처가 없을 때의 기존 출처는 그대로 둔다.
     * 이미 "검수 완료"면 상태는 바꾸지 않는다 — 입력할 때마다 관리자가 다시 완료로 돌려놓아야 했다.
     */
    @Transactional
    public void markNeedsReview(AdminReviewTarget target, Long targetId, String sourceUrl) {
        AdminReviewDto current = getReview(target, targetId);
        boolean hasNewSource = sourceUrl != null && !sourceUrl.isBlank();
        AdminReviewStatus status = current.reviewStatus() == AdminReviewStatus.REVIEWED
                ? AdminReviewStatus.REVIEWED : AdminReviewStatus.NEEDS_REVIEW;
        saveReview(target, targetId, new AdminReviewDto(status,
                hasNewSource ? sourceUrl : current.sourceUrl(), current.reviewMemo()));
    }
}
