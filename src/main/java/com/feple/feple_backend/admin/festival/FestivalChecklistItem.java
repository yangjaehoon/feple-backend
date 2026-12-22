package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewStatus;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import java.util.List;

/**
 * 페스티벌 상세 상단의 완성도 체크리스트 한 줄. 페스티벌을 하나씩 열어 보지 않아도 무엇이 비었는지 보이게 한다.
 *
 * @param section 해당 섹션 앵커(#info 등)
 */
public record FestivalChecklistItem(String label, boolean done, String detail, String section) {

    /** 상세 화면에 이미 읽어 둔 데이터로 만든다(추가 쿼리 없음) */
    static List<FestivalChecklistItem> of(FestivalDetailDto detail, AdminReviewDto festivalReview,
                                          AdminReviewDto lineupReview) {
        FestivalResponseDto festival = detail.festival();
        int lineup = detail.participatingArtists().size();
        int timetable = detail.timetableEntries().size();
        int links = detail.ticketLinks().size();
        int booths = detail.booths().size();
        boolean coordinates = festival.getLatitude() != null && festival.getLongitude() != null;
        return List.of(
                new FestivalChecklistItem("포스터", festival.getPosterUrl() != null, null, "info"),
                new FestivalChecklistItem("기간·장소", festival.getStartDate() != null && hasText(festival.getLocation()),
                        null, "info"),
                new FestivalChecklistItem("좌표", coordinates, coordinates ? null : "지도에 표시되지 않습니다", "info"),
                new FestivalChecklistItem("라인업", lineup > 0, lineup + "팀", "artists"),
                new FestivalChecklistItem("타임테이블", timetable > 0, timetable + "개 공연", "timetable"),
                new FestivalChecklistItem("예매 링크", links > 0, links + "개", "ticket-links"),
                new FestivalChecklistItem("부스", booths > 0, booths + "개", "booths"),
                reviewItem("페스티벌 정보 검수", festivalReview),
                reviewItem("라인업 검수", lineupReview));
    }

    // 검수는 "검수 완료"일 때만 완료로 본다. 표시가 없으면 아직 아무도 보지 않은 것이다.
    private static FestivalChecklistItem reviewItem(String label, AdminReviewDto review) {
        AdminReviewStatus status = review.reviewStatus();
        return new FestivalChecklistItem(label, status == AdminReviewStatus.REVIEWED,
                status != null ? status.getLabel() : "표시 없음", "review");
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }
}
