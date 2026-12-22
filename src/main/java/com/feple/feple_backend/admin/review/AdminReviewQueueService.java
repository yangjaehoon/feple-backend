package com.feple.feple_backend.admin.review;

import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 검수 상태가 붙은 항목을 종류별로 모아 보여준다. 페스티벌 정보·라인업·셋리스트가 각 화면에 흩어져 있어
 * 사람이 확인할 대상을 한곳에서 보고, 확인한 것은 골라서 한꺼번에 검수 완료로 바꾸게 한다.
 * 삭제된 페스티벌·아티스트의 항목은 보여주지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReviewQueueService {

    private final AdminReviewRepository adminReviewRepository;
    private final FestivalRepository festivalRepository;
    private final ArtistFestivalRepository artistFestivalRepository;

    /** 종류 → 건수. 삭제된(휴지통) 대상은 화면에 보이지 않으므로 세지 않는다. */
    public Map<AdminReviewTarget, Long> countByTarget(AdminReviewStatus status) {
        Map<AdminReviewTarget, Long> counts = new EnumMap<>(AdminReviewTarget.class);
        for (AdminReviewTarget target : AdminReviewTarget.values()) {
            counts.put(target, switch (target) {
                case FESTIVAL, LINEUP -> adminReviewRepository.countOnLiveFestivals(target, status);
                case SETLIST -> adminReviewRepository.countOnLiveAppearances(target, status);
                case ARTIST -> adminReviewRepository.countOnLiveArtists(target, status);
            });
        }
        return counts;
    }

    /** 최근에 바뀐 순서. 아티스트는 아티스트 목록 화면에서 다루므로 지원하지 않는다. */
    public List<ReviewQueueItem> getItems(AdminReviewTarget target, AdminReviewStatus status) {
        List<AdminReview> reviews = adminReviewRepository.findByTargetTypeAndStatusOrderByUpdatedAtDesc(target, status);
        List<Long> ids = reviews.stream().map(AdminReview::getTargetId).toList();
        return switch (target) {
            case FESTIVAL, LINEUP -> festivalItems(target, reviews, ids);
            case SETLIST -> setlistItems(reviews, ids);
            case ARTIST -> throw new IllegalArgumentException("아티스트 검수는 아티스트 목록에서 다룹니다.");
        };
    }

    private List<ReviewQueueItem> festivalItems(AdminReviewTarget target, List<AdminReview> reviews, List<Long> ids) {
        Map<Long, Festival> festivals = festivalRepository.findAllById(ids).stream()
                .filter(festival -> !festival.isDeleted())
                .collect(Collectors.toMap(Festival::getId, Function.identity()));
        // 페스티벌 정보는 검수 카드로, 라인업은 라인업 카드로 보낸다
        String anchor = target == AdminReviewTarget.FESTIVAL ? "#review" : "#artists";
        return reviews.stream().filter(review -> festivals.containsKey(review.getTargetId()))
                .map(review -> {
                    Festival festival = festivals.get(review.getTargetId());
                    return item(review, festival.getTitle(), period(festival),
                            "/admin/festivals/" + festival.getId() + anchor);
                }).toList();
    }

    private List<ReviewQueueItem> setlistItems(List<AdminReview> reviews, List<Long> ids) {
        Map<Long, ArtistFestival> appearances = ids.isEmpty() ? Map.of()
                : artistFestivalRepository.findAllWithArtistAndFestivalByIdIn(ids).stream()
                        .filter(appearance -> !appearance.isArtistOrFestivalDeleted())
                        .collect(Collectors.toMap(ArtistFestival::getId, Function.identity()));
        return reviews.stream().filter(review -> appearances.containsKey(review.getTargetId()))
                .map(review -> {
                    ArtistFestival appearance = appearances.get(review.getTargetId());
                    return item(review, appearance.getArtistName(), appearance.getFestivalTitle(),
                            "/admin/artists/" + appearance.getArtistId() + "/setlist/" + appearance.getId());
                }).toList();
    }

    private static ReviewQueueItem item(AdminReview review, String title, String subtitle, String link) {
        return new ReviewQueueItem(review.getTargetId(), title, subtitle, link, AdminReviewDto.from(review),
                review.getUpdatedAt());
    }

    private static String period(Festival festival) {
        if (festival.getStartDate() == null) return null;
        if (festival.getEndDate() == null || festival.getEndDate().equals(festival.getStartDate())) {
            return festival.getStartDate().toString();
        }
        return festival.getStartDate() + " ~ " + festival.getEndDate();
    }
}
