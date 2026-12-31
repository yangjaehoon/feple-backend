package com.feple.feple_backend.certification.dto;

import com.feple.feple_backend.certification.entity.FestivalCertification;

import java.time.format.DateTimeFormatter;

public record FestivalReviewDto(
        Long reviewId,
        String nickname,
        Integer rating,
        String userReview,
        String ratedAt,
        int likeCount,
        boolean likedByMe,
        // 내 후기면 앱이 신고 버튼을 숨긴다 (서버도 자기 후기 신고를 거부)
        boolean mine
) {
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    public static FestivalReviewDto from(FestivalCertification cert, boolean likedByMe, boolean mine) {
        return new FestivalReviewDto(
                cert.getId(),
                cert.getUserNickname(),
                cert.getRating(),
                cert.getUserReview(),
                cert.getRatedAt() != null ? cert.getRatedAt().format(FORMATTER) : null,
                cert.getLikeCount(),
                likedByMe,
                mine
        );
    }
}
