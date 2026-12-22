package com.feple.feple_backend.admin.review;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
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

    /** 한 번에 바꿀 수 있는 대상 수. 목록 화면의 선택 단위(페이지)보다 넉넉하다. */
    public static final int BULK_MAX = 500;

    /**
     * 여러 대상의 검수 상태를 한 트랜잭션으로 바꾼다. 출처·메모는 그대로 두고, status가 null이면 검수 표시를
     * 지운다(출처·메모도 없으면 행을 지운다). 대상마다 요청을 보내면 수십 건에서 시간이 초과돼 한 번에 처리한다.
     * 없거나 삭제된 대상의 id는 건너뛴다 — 오래 열어 둔 화면에서 보내도 주인 없는 검수 행이 생기지 않는다.
     *
     * @return 바꾼 대상 수
     */
    @Transactional
    public int changeStatus(AdminReviewTarget target, Collection<Long> targetIds, AdminReviewStatus status) {
        Set<Long> ids = targetIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            throw new InvalidRequestException("검수 상태를 바꿀 항목을 선택해주세요.");
        }
        if (ids.size() > BULK_MAX) {
            throw new InvalidRequestException("한 번에 " + BULK_MAX + "건까지 바꿀 수 있습니다.");
        }
        ids.retainAll(liveTargetIds(target, ids));
        if (ids.isEmpty()) return 0;
        Map<Long, AdminReview> existing = adminReviewRepository.findByTargetTypeAndTargetIdIn(target, ids).stream()
                .collect(Collectors.toMap(AdminReview::getTargetId, Function.identity()));
        int changed = 0;
        for (Long id : ids) {
            AdminReview review = existing.get(id);
            if (review == null && status == null) continue;
            if (review == null) review = new AdminReview(target, id);
            if (review.getId() != null && review.getStatus() == status) continue;
            review.changeStatus(status);
            if (review.isBlank()) {
                adminReviewRepository.delete(review);
            } else {
                adminReviewRepository.save(review);
            }
            changed++;
        }
        return changed;
    }

    private Set<Long> liveTargetIds(AdminReviewTarget target, Set<Long> ids) {
        return switch (target) {
            case FESTIVAL, LINEUP -> adminReviewRepository.findLiveFestivalIds(ids);
            case SETLIST -> adminReviewRepository.findLiveAppearanceIds(ids);
            case ARTIST -> adminReviewRepository.findLiveArtistIds(ids);
        };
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
