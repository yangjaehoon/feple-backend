package com.feple.feple_backend.admin.support;

import com.feple.feple_backend.global.bulk.BulkResult;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * 일괄 입력 한 종류의 처리 내용. of(...)로 만들고 whenSaved·checkedBy로 덧붙인다.
 *
 * @param action      입력을 처리하는 서비스 호출(미리보기에서는 같은 호출을 실행한 뒤 되돌린다)
 * @param preview     따로 준 미리보기. null이면 action을 되돌릴 트랜잭션에서 실행한다
 * @param onSaved     실제로 저장했을 때만 할 일(감사 로그 등)
 * @param count       저장 확인용으로 셀 대상. null이면 세지 않는다
 * @param onError     예상하지 못한 오류의 로그
 * @param failMessage 예상하지 못한 오류일 때 보여줄 문구
 */
public record BulkInputTask(Supplier<BulkResult> action, Supplier<BulkResult> preview, Consumer<BulkResult> onSaved,
                            Count count, Consumer<Exception> onError, String failMessage) {

    /** label: 화면에 보일 이름(예: "타임테이블 공연 수") */
    public record Count(String label, IntSupplier counter) {}

    public static BulkInputTask of(Supplier<BulkResult> action, Consumer<Exception> onError, String failMessage) {
        return new BulkInputTask(action, null, result -> { }, null, onError, failMessage);
    }

    /** 외부 API 호출처럼 트랜잭션 안에서 실행하면 안 되는 처리의 미리보기 */
    public BulkInputTask previewedBy(Supplier<BulkResult> next) {
        return new BulkInputTask(action, next, onSaved, count, onError, failMessage);
    }

    public BulkInputTask whenSaved(Consumer<BulkResult> next) {
        return new BulkInputTask(action, preview, next, count, onError, failMessage);
    }

    public BulkInputTask checkedBy(String label, IntSupplier counter) {
        return new BulkInputTask(action, preview, onSaved, new Count(label, counter), onError, failMessage);
    }
}
