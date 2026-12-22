package com.feple.feple_backend.admin.support;

import com.feple.feple_backend.global.bulk.BulkResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

/**
 * 관리자 화면에 성공·실패 알림이 실리면 그 내용을 세션에 "최근 처리 결과"로 남기고, 모든 관리자 화면의
 * 사이드바에 보여준다. 알림 문구는 다음 화면에서 사라지므로, 자동화 도구가 저장 결과를 나중에도
 * 확인할 수 있게 하기 위함이다.
 */
@Component
public class AdminActionResultInterceptor implements HandlerInterceptor {

    static final String SESSION_KEY = "adminLastActionResult";
    static final String MODEL_KEY = "lastActionResult";

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response,
                           Object handler, ModelAndView modelAndView) {
        if (modelAndView == null || !modelAndView.hasView() || isRedirect(modelAndView)) return;
        HttpSession session = request.getSession(false);
        if (session == null) return;
        AdminActionResult current = fromModel(modelAndView.getModel());
        if (current != null) {
            session.setAttribute(SESSION_KEY, current);
        }
        modelAndView.addObject(MODEL_KEY, session.getAttribute(SESSION_KEY));
    }

    private static boolean isRedirect(ModelAndView modelAndView) {
        String viewName = modelAndView.getViewName();
        return viewName != null && viewName.startsWith("redirect:");
    }

    // 리다이렉트 뒤 화면에 실린 플래시 알림, 또는 입력 오류로 다시 그린 폼의 오류 목록
    private static AdminActionResult fromModel(Map<String, Object> model) {
        if (model.get("errorMessage") instanceof String message) return result(AdminActionResult.ERROR, message);
        if (model.get("errors") instanceof Collection<?> errors && !errors.isEmpty()) {
            return result(AdminActionResult.ERROR, String.join(" / ", errors.stream().map(String::valueOf).toList()));
        }
        if (model.get("bulkResult") instanceof BulkResult bulk) {
            return bulkResult(bulk, model.get("bulkOutcome") instanceof BulkOutcome outcome ? outcome : null);
        }
        if (model.get("successMessage") instanceof String message) return result(AdminActionResult.SUCCESS, message);
        return null;
    }

    // 미리보기는 저장하지 않았다고 분명히 남기고, 저장했으면 다시 센 건수를 덧붙인다
    private static AdminActionResult bulkResult(BulkResult bulk, BulkOutcome outcome) {
        if (outcome != null && outcome.isPreview()) {
            return result(AdminActionResult.PREVIEW, "일괄 입력 미리보기(저장 안 함) " + bulk.getSummary());
        }
        String check = outcome != null && outcome.check() != null ? " · " + outcome.check().getMessage() : "";
        return result(bulkStatus(bulk), "일괄 입력 " + bulk.getSummary() + check);
    }

    private static String bulkStatus(BulkResult bulk) {
        if (bulk.count(BulkResult.Status.FAILED) == 0) return AdminActionResult.SUCCESS;
        return bulk.savedCount() > 0 ? AdminActionResult.PARTIAL : AdminActionResult.ERROR;
    }

    private static AdminActionResult result(String status, String message) {
        return new AdminActionResult(status, message, LocalDateTime.now());
    }
}
