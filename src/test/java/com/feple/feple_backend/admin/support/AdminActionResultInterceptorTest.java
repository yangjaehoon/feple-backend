package com.feple.feple_backend.admin.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.global.bulk.BulkResult;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.ModelAndView;

class AdminActionResultInterceptorTest {

    private final AdminActionResultInterceptor interceptor = new AdminActionResultInterceptor();
    private final MockHttpSession session = new MockHttpSession();

    private ModelAndView render(String view, Object... keyValues) {
        ModelAndView modelAndView = new ModelAndView(view);
        for (int i = 0; i < keyValues.length; i += 2) {
            modelAndView.addObject((String) keyValues[i], keyValues[i + 1]);
        }
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        interceptor.postHandle(request, new MockHttpServletResponse(), new Object(), modelAndView);
        return modelAndView;
    }

    private static AdminActionResult shown(ModelAndView modelAndView) {
        return (AdminActionResult) modelAndView.getModel().get(AdminActionResultInterceptor.MODEL_KEY);
    }

    @Test
    void 알림이_있으면_최근_처리_결과로_남기고_다음_화면에서도_보여준다() {
        AdminActionResult saved = shown(render("admin/artist/list", "successMessage", "저장되었습니다."));
        AdminActionResult later = shown(render("admin/festival/list"));

        assertThat(saved.status()).isEqualTo(AdminActionResult.SUCCESS);
        assertThat(saved.message()).isEqualTo("저장되었습니다.");
        assertThat(later).isEqualTo(saved);
    }

    @Test
    void 오류_알림과_폼_입력_오류는_실패로_남긴다() {
        assertThat(shown(render("v", "errorMessage", "권한이 없습니다.")).status()).isEqualTo(AdminActionResult.ERROR);
        assertThat(shown(render("v", "errors", List.of("이름은 필수입니다.", "장르를 고르세요."))).message())
                .isEqualTo("이름은 필수입니다. / 장르를 고르세요.");
        assertThat(shown(render("v", "errors", List.of()))).isNotNull();
    }

    @Test
    void 일괄_입력_결과는_요약을_남기고_실패가_있으면_성공으로_표시하지_않는다() {
        BulkResult allAdded = new BulkResult(List.of(BulkResult.Row.added("a", "b")));
        BulkResult someFailed = new BulkResult(List.of(BulkResult.Row.added("a", "b"), BulkResult.Row.failed("c", "d")));
        BulkResult allFailed = new BulkResult(List.of(BulkResult.Row.failed("c", "d")));

        assertThat(shown(render("v", "bulkResult", allAdded)).message()).isEqualTo("일괄 입력 " + allAdded.getSummary());
        assertThat(shown(render("v", "bulkResult", allAdded)).status()).isEqualTo(AdminActionResult.SUCCESS);
        assertThat(shown(render("v", "bulkResult", someFailed)).status()).isEqualTo(AdminActionResult.PARTIAL);
        assertThat(shown(render("v", "bulkResult", allFailed)).status()).isEqualTo(AdminActionResult.ERROR);
    }

    @Test
    void 일괄_입력_미리보기는_저장하지_않았다고_남기고_저장은_다시_센_건수를_덧붙인다() {
        BulkResult allAdded = new BulkResult(List.of(BulkResult.Row.added("a", "b")));
        BulkOutcome preview = new BulkOutcome(BulkOutcome.Mode.PREVIEW, "f", "/x", List.of(), List.of(), null);
        BulkOutcome saved = new BulkOutcome(BulkOutcome.Mode.SAVED, "f", null, List.of(), List.of(),
                new BulkOutcome.SavedCheck("예매 링크 수", 1, 2));

        AdminActionResult previewed = shown(render("v", "bulkResult", allAdded, "bulkOutcome", preview));
        assertThat(previewed.status()).isEqualTo(AdminActionResult.PREVIEW);
        assertThat(previewed.message()).startsWith("일괄 입력 미리보기(저장 안 함)");
        assertThat(shown(render("v", "bulkResult", allAdded, "bulkOutcome", saved)).message())
                .isEqualTo("일괄 입력 " + allAdded.getSummary() + " · 저장 뒤 다시 센 예매 링크 수: 1 → 2 (+1)");
    }

    @Test
    void 리다이렉트는_건너뛴다() {
        ModelAndView redirect = render("redirect:/admin", "successMessage", "x");

        assertThat(shown(redirect)).isNull();
        assertThat(session.getAttribute(AdminActionResultInterceptor.SESSION_KEY)).isNull();
    }
}
