package com.feple.feple_backend.admin.support;

import com.feple.feple_backend.global.bulk.BulkResult;
import java.util.List;

/**
 * 일괄 입력을 처리한 방식과 화면에 덧붙일 것(alerts 프래그먼트가 BulkResult 표와 함께 보여준다).
 *
 * @param mode          미리보기였는지, 저장했는지, 입력 전체가 거부됐는지
 * @param formId        결과를 보여주고 다시 채울 폼의 id
 * @param confirmAction 미리보기 뒤 "이대로 저장"이 보낼 주소(미리보기일 때만)
 * @param confirmFields "이대로 저장"이 다시 보낼 값(미리보기일 때만)
 * @param refillFields  입력 폼에 다시 채울 값. 미리보기·거부는 제출한 그대로, 저장은 실패한 줄만(없으면 비움)
 * @param check         저장 뒤 다시 센 건수(저장했고 셀 대상이 있을 때만)
 */
public record BulkOutcome(Mode mode, String formId, String confirmAction, List<Field> confirmFields,
                          List<Field> refillFields, SavedCheck check) {

    public enum Mode { PREVIEW, SAVED, REJECTED }

    public record Field(String name, String value) {}

    /** 저장 전과 저장 트랜잭션이 끝난 뒤 DB에서 다시 센 건수 — 알림 문구만 믿지 않고 반영됐는지 확인한다. */
    public record SavedCheck(String label, int before, int after) {

        public String getMessage() {
            return "저장 뒤 다시 센 " + label + ": " + before + " → " + after + " (" + signed(after - before) + ")";
        }

        private static String signed(int difference) {
            return difference > 0 ? "+" + difference : String.valueOf(difference);
        }
    }

    public BulkOutcome {
        confirmFields = List.copyOf(confirmFields);
        refillFields = List.copyOf(refillFields);
    }

    static BulkOutcome previewed(BulkInputRequest request) {
        return new BulkOutcome(Mode.PREVIEW, request.formId(), request.action(), request.fields(), request.fields(), null);
    }

    static BulkOutcome saved(BulkInputRequest request, BulkResult result, SavedCheck check) {
        List<Field> refill = result.hasFailures()
                ? request.fieldsWithText(String.join("\n", result.failedLines())) : List.of();
        return new BulkOutcome(Mode.SAVED, request.formId(), null, List.of(), refill, check);
    }

    // 입력이 비었거나 너무 길어 통째로 거부됐을 때 — 입력한 내용을 잃지 않게 그대로 다시 채운다
    static BulkOutcome rejected(BulkInputRequest request) {
        return new BulkOutcome(Mode.REJECTED, request.formId(), null, List.of(), request.fields(), null);
    }

    public boolean isPreview() {
        return mode == Mode.PREVIEW;
    }

    public boolean isRefillsFailedLines() {
        return mode == Mode.SAVED && !refillFields.isEmpty();
    }
}
