package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.admin.review.AdminReviewDto;

/** 페스티벌 상세의 출처·검수 폼. 한쪽만 저장돼 다른 쪽 입력이 사라지지 않도록 함께 받는다. */
record FestivalReviewForm(AdminReviewDto info, AdminReviewDto lineup) {

    FestivalReviewForm {
        info = info == null ? AdminReviewDto.EMPTY : info;
        lineup = lineup == null ? AdminReviewDto.EMPTY : lineup;
    }
}
