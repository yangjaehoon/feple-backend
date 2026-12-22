package com.feple.feple_backend.admin.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.admin.support.BulkOutcome.Field;
import com.feple.feple_backend.admin.support.BulkOutcome.Mode;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class BulkInputRunnerTest {

    // 트랜잭션 없이 콜백을 실행하고, 되돌리기로 표시됐는지만 기록한다
    static final class RecordingTransactions implements TransactionOperations {
        final List<TransactionStatus> statuses = new ArrayList<>();

        @Override
        public <T> T execute(TransactionCallback<T> action) {
            SimpleTransactionStatus status = Mockito.spy(new SimpleTransactionStatus());
            statuses.add(status);
            return action.doInTransaction(status);
        }
    }

    private final RecordingTransactions transactions = new RecordingTransactions();
    private final BulkInputRunner runner = new BulkInputRunner(transactions);
    private final RedirectAttributesModelMap ra = new RedirectAttributesModelMap();
    private final List<BulkResult> logged = new ArrayList<>();
    private final AtomicInteger stored = new AtomicInteger(3);

    private final BulkResult result = new BulkResult(List.of(
            Row.added("2026-08-07, 아이유", "추가"),
            Row.failed("2026-08-07, 없는 가수", "아티스트를 찾지 못했습니다."),
            Row.failed("이상한 줄", "형식이 맞지 않습니다.")));

    private static BulkInputRequest request(boolean preview) {
        MockHttpServletRequest http = new MockHttpServletRequest("POST", "/admin/festivals/1/artists/bulk");
        http.addParameter("lineupText", "2026-08-07, 아이유\n2026-08-07, 없는 가수\n이상한 줄");
        http.addParameter("sourceUrl", "https://src.example");
        http.addParameter("saveUnregisteredAsCandidates", "true");
        http.addParameter("_csrf", "token");
        if (preview) http.addParameter(BulkInputRequest.PREVIEW_PARAM, "true");
        return BulkInputRequest.from(http, "lineup-bulk-form", "lineupText");
    }

    private BulkInputTask task() {
        return BulkInputTask.of(() -> {
                    stored.addAndGet(1);
                    return result;
                }, e -> { }, "실패")
                .whenSaved(logged::add)
                .checkedBy("라인업 아티스트 수", stored::get);
    }

    private BulkOutcome outcome() {
        return (BulkOutcome) ra.getFlashAttributes().get(BulkInputRunner.OUTCOME_ATTRIBUTE);
    }

    @Test
    void 미리보기는_같은_처리를_되돌릴_트랜잭션에서_실행하고_저장_뒤_할_일은_하지_않는다() {
        runner.run(request(true), task(), ra);

        assertThat(transactions.statuses).singleElement().matches(TransactionStatus::isRollbackOnly);
        // 커밋할 때에야 나는 제약 위반도 드러나게 되돌리기 전에 flush한다
        Mockito.verify(transactions.statuses.get(0)).flush();
        assertThat(logged).isEmpty();
        assertThat(ra.getFlashAttributes().get(BulkInputRunner.RESULT_ATTRIBUTE)).isEqualTo(result);
        assertThat(outcome().isPreview()).isTrue();
        assertThat(outcome().check()).isNull();
        assertThat(outcome().confirmAction()).isEqualTo("/admin/festivals/1/artists/bulk");
        // "이대로 저장"은 미리보기 표시와 CSRF 토큰 없이 제출한 값을 그대로 다시 보낸다
        assertThat(outcome().confirmFields()).extracting(Field::name)
                .containsExactly("lineupText", "sourceUrl", "saveUnregisteredAsCandidates");
        assertThat(outcome().refillFields()).isEqualTo(outcome().confirmFields());
    }

    @Test
    void 저장하면_저장_전후로_다시_세고_실패한_줄만_입력칸에_다시_채운다() {
        runner.run(request(false), task(), ra);

        assertThat(transactions.statuses).isEmpty();
        assertThat(logged).containsExactly(result);
        assertThat(outcome().mode()).isEqualTo(Mode.SAVED);
        assertThat(outcome().check()).isEqualTo(new BulkOutcome.SavedCheck("라인업 아티스트 수", 3, 4));
        assertThat(outcome().check().getMessage()).isEqualTo("저장 뒤 다시 센 라인업 아티스트 수: 3 → 4 (+1)");
        assertThat(outcome().isRefillsFailedLines()).isTrue();
        assertThat(outcome().refillFields()).contains(
                new Field("lineupText", "2026-08-07, 없는 가수\n이상한 줄"),
                new Field("saveUnregisteredAsCandidates", "true"));
    }

    @Test
    void 모두_저장되면_입력칸을_다시_채우지_않는다() {
        BulkResult allAdded = new BulkResult(List.of(Row.added("2026-08-07, 아이유", "추가")));

        runner.run(request(false), BulkInputTask.of(() -> allAdded, e -> { }, "실패"), ra);

        assertThat(outcome().refillFields()).isEmpty();
        assertThat(outcome().isRefillsFailedLines()).isFalse();
    }

    @Test
    void 입력_전체가_거부되면_오류를_알리고_입력한_내용을_그대로_다시_채운다() {
        runner.run(request(false), BulkInputTask.of(() -> {
            throw new InvalidRequestException("입력한 내용이 없습니다.");
        }, e -> { }, "실패"), ra);

        assertThat(ra.getFlashAttributes().get("errorMessage")).isEqualTo("입력한 내용이 없습니다.");
        assertThat(ra.getFlashAttributes()).doesNotContainKey(BulkInputRunner.RESULT_ATTRIBUTE);
        assertThat(outcome().mode()).isEqualTo(Mode.REJECTED);
        assertThat(outcome().refillFields()).extracting(Field::name).contains("lineupText", "sourceUrl");
    }

    @Test
    void 따로_준_미리보기가_있으면_트랜잭션으로_감싸지_않고_그것을_쓴다() {
        BulkResult previewed = new BulkResult(List.of(Row.added("a", "미리보기")));

        runner.run(request(true), task().previewedBy(() -> previewed), ra);

        assertThat(transactions.statuses).isEmpty();
        assertThat(ra.getFlashAttributes().get(BulkInputRunner.RESULT_ATTRIBUTE)).isEqualTo(previewed);
        assertThat(stored.get()).isEqualTo(3);
    }

    @Test
    void 저장이_끝난_뒤의_로그나_다시_세기가_실패해도_저장_결과를_보여준다() {
        BulkInputTask failingAfterSave = BulkInputTask.of(() -> result, e -> { }, "실패")
                .whenSaved(r -> {
                    throw new IllegalStateException("로그 실패");
                })
                // 저장 전에는 세지고, 저장 뒤 다시 셀 때만 실패한다
                .checkedBy("라인업 아티스트 수", () -> {
                    if (stored.incrementAndGet() > 4) throw new IllegalStateException("다시 세기 실패");
                    return 3;
                });

        runner.run(request(false), failingAfterSave, ra);

        assertThat(ra.getFlashAttributes()).doesNotContainKey("errorMessage");
        assertThat(ra.getFlashAttributes().get(BulkInputRunner.RESULT_ATTRIBUTE)).isEqualTo(result);
        assertThat(outcome().mode()).isEqualTo(Mode.SAVED);
    }
}
