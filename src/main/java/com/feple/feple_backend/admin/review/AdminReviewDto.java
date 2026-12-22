package com.feple.feple_backend.admin.review;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.Locale;

/**
 * 출처·검수 입력값이자 화면 표시값. 다른 폼(아티스트 등록 등)에 함께 실려 오므로 필드 이름이 겹치지 않게 한다.
 * 빈 문자열은 null로 통일한다.
 */
public record AdminReviewDto(AdminReviewStatus reviewStatus, String sourceUrl, String reviewMemo) {

    public static final AdminReviewDto EMPTY = new AdminReviewDto(null, null, null);

    private static final int MAX_LENGTH = 1000;

    public AdminReviewDto {
        sourceUrl = blankToNull(sourceUrl);
        reviewMemo = blankToNull(reviewMemo);
    }

    static AdminReviewDto from(AdminReview review) {
        return new AdminReviewDto(review.getStatus(), review.getSourceUrl(), review.getMemo());
    }

    boolean isEmpty() {
        return reviewStatus == null && sourceUrl == null && reviewMemo == null;
    }

    /** 다른 데이터를 먼저 저장하는 호출부가 저장 전에 미리 확인할 수 있게 공개한다. */
    public void validate() {
        if (reviewMemo != null && reviewMemo.length() > MAX_LENGTH) {
            throw new InvalidRequestException("검수 메모는 " + MAX_LENGTH + "자 이하여야 합니다.");
        }
        if (sourceUrl == null) return;
        if (sourceLink() == null) {
            throw new InvalidRequestException("출처 URL은 http:// 또는 https://로 시작해야 합니다.");
        }
        if (sourceUrl.length() > MAX_LENGTH) {
            throw new InvalidRequestException("출처 URL은 " + MAX_LENGTH + "자 이하여야 합니다.");
        }
    }

    /**
     * 출처 URL만 받는 곳(일괄 입력)에서 무엇이든 저장하기 전에 확인한다. 비어 있으면 null을, 아니면 다듬은 값을
     * 돌려준다 — 저장 도중 검수 정보에서 거부되면 그때까지 저장한 내용이 함께 롤백되므로 미리 거른다.
     */
    public static String requireValidSourceUrl(String sourceUrl) {
        AdminReviewDto review = new AdminReviewDto(null, sourceUrl, null);
        review.validate();
        return review.sourceUrl();
    }

    /** 화면에서 링크로 열어도 되는 출처. 검증 전 입력값도 화면에 그려지므로 javascript: 같은 주소는 null로 돌려준다. */
    public String sourceLink() {
        if (sourceUrl == null) return null;
        String lowerCased = sourceUrl.toLowerCase(Locale.ROOT);
        return lowerCased.startsWith("http://") || lowerCased.startsWith("https://") ? sourceUrl : null;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
