package com.feple.feple_backend.admin.support;

import com.feple.feple_backend.admin.support.BulkOutcome.SavedCheck;
import com.feple.feple_backend.global.bulk.BulkResult;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 여러 줄 일괄 입력의 미리보기·저장·저장 확인을 한곳에서 처리하고, 결과(bulkResult)와 덧붙일 것(bulkOutcome)을
 * flash로 넘긴다. 오류 처리는 AdminActionUtils.tryAction과 같다.
 *
 * <p>미리보기는 저장과 같은 서비스 호출을 하나의 트랜잭션 안에서 실행한 뒤 되돌린다. 해석 규칙을 따로 두지 않으니
 * 미리보기 결과가 실제 저장 결과와 어긋나지 않는다. 서비스의 @Transactional은 이 트랜잭션에 합류하고, 팔로워 알림 등은
 * 커밋 뒤(AFTER_COMMIT)에만 나가므로 되돌린 미리보기에서는 나가지 않는다. 외부 API를 부르는 처리처럼 트랜잭션을
 * 길게 잡으면 안 되는 종류는 BulkInputTask.previewedBy로 미리보기를 따로 준다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BulkInputRunner {

    static final String RESULT_ATTRIBUTE = "bulkResult";
    static final String OUTCOME_ATTRIBUTE = "bulkOutcome";

    private final TransactionOperations transactionOperations;

    public void run(BulkInputRequest request, BulkInputTask task, RedirectAttributes ra) {
        AdminActionUtils.tryAction(
                () -> {
                    if (request.preview()) {
                        ra.addFlashAttribute(RESULT_ATTRIBUTE, previewWithoutSaving(task));
                        ra.addFlashAttribute(OUTCOME_ATTRIBUTE, BulkOutcome.previewed(request));
                    } else {
                        save(request, task, ra);
                    }
                },
                null, task.onError(), task.failMessage(), ra);
        if (!ra.getFlashAttributes().containsKey(OUTCOME_ATTRIBUTE)) {
            ra.addFlashAttribute(OUTCOME_ATTRIBUTE, BulkOutcome.rejected(request));
        }
    }

    private BulkResult previewWithoutSaving(BulkInputTask task) {
        if (task.preview() != null) return task.preview().get();
        return previewInRolledBackTransaction(transactionOperations, task.action());
    }

    /**
     * action을 되돌릴 트랜잭션 안에서 실행한다. 되돌리기 전에 flush해, 실제 저장이 커밋할 때에야 나는
     * DB 제약 위반도 미리보기에서 드러나게 한다.
     */
    public static <T> T previewInRolledBackTransaction(TransactionOperations transactions, Supplier<T> action) {
        return transactions.execute(status -> {
            status.setRollbackOnly();
            T result = action.get();
            status.flush();
            return result;
        });
    }

    /**
     * 셀 대상은 저장 전과, 저장 트랜잭션이 끝난 뒤(서비스 호출이 돌아온 뒤) 다시 센다. 저장이 커밋된 뒤의 일(로그·다시
     * 세기)이 실패해도 저장 결과는 그대로 보여준다 — 실패로 보이면 같은 내용을 다시 넣게 되기 때문이다.
     */
    private static void save(BulkInputRequest request, BulkInputTask task, RedirectAttributes ra) {
        Integer before = task.count() == null ? null : task.count().counter().getAsInt();
        BulkResult result = task.action().get();
        ra.addFlashAttribute(RESULT_ATTRIBUTE, result);
        ra.addFlashAttribute(OUTCOME_ATTRIBUTE, BulkOutcome.saved(request, result, null));
        try {
            task.onSaved().accept(result);
        } catch (RuntimeException e) {
            log.error("일괄 입력 저장 뒤 처리 실패 form={}", request.formId(), e);
        }
        if (before == null) return;
        try {
            SavedCheck check = new SavedCheck(task.count().label(), before, task.count().counter().getAsInt());
            ra.addFlashAttribute(OUTCOME_ATTRIBUTE, BulkOutcome.saved(request, result, check));
        } catch (RuntimeException e) {
            log.warn("일괄 입력 저장 뒤 다시 세기 실패 form={}", request.formId(), e);
        }
    }
}
