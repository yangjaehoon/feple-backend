package com.feple.feple_backend.admin.review;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** 검수 상태 일괄 변경 폼. ids는 목록에서 고른 대상 id들이다. */
@Getter
@Setter
public class ReviewBulkForm {
    private List<Long> ids = new ArrayList<>();
    private ReviewBulkAction action;

    // 없거나 삭제된 대상은 건너뛰므로 고른 수와 바꾼 수가 다를 수 있다
    String successMessage(int changed) {
        return "선택한 " + ids.size() + "건 중 " + changed + "건을 '" + action.getLabel() + "' 처리했습니다.";
    }
}
