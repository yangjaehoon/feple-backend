package com.feple.feple_backend.admin.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.session.InvalidSessionStrategy;
import org.springframework.security.web.session.SessionInformationExpiredEvent;
import org.springframework.security.web.session.SessionInformationExpiredStrategy;
import org.springframework.stereotype.Component;

/**
 * 관리자 로그인이 없거나 끊겼을 때의 응답. 로그인 화면으로 그냥 보내면 저장 요청이 성공한 것처럼 보일 수
 * 있어(자동화 도구·AI 브라우저가 특히 헷갈린다) 다음처럼 구분한다.
 * <ul>
 *   <li>화면 이동이 아닌 요청(fetch 등): 401과 JSON 안내</li>
 *   <li>화면 이동: 만료 이유를 붙여 로그인 화면으로 보낸다. 저장 요청(POST 등)이었다면 저장되지 않았다고 표시한다.
 *       로그인 화면은 이 경우 401 상태로 응답한다({@link AdminLoginController}).</li>
 * </ul>
 */
@Component
public class AdminSessionEndHandler
        implements AuthenticationEntryPoint, InvalidSessionStrategy, SessionInformationExpiredStrategy {

    /** 로그인 시간이 지나 세션이 끝남 */
    static final String REASON_TIMEOUT = "timeout";
    /** 다른 기기에서 같은 계정으로 로그인해 세션이 끝남 */
    static final String REASON_EXPIRED = "expired";

    private static final String LOGIN_PATH = "/admin/login";
    private static final String NAVIGATE_MODE = "navigate";

    // 로그인한 적 없는 접근. 브라우저에 만료된 세션 쿠키가 남아 있으면 시간 만료로 본다.
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        boolean sessionTimedOut = request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid();
        if (sessionTimedOut) {
            respond(request, response, REASON_TIMEOUT);
        } else if (isPageNavigation(request)) {
            response.sendRedirect(request.getContextPath() + LOGIN_PATH);
        } else {
            writeUnauthorized(response, "LOGIN_REQUIRED", "로그인이 필요합니다.");
        }
    }

    @Override
    public void onInvalidSessionDetected(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // 새 세션을 만들어 두지 않으면 같은 만료 쿠키로 오는 다음 요청마다 다시 이 처리를 탄다
        request.getSession(true);
        respond(request, response, REASON_TIMEOUT);
    }

    @Override
    public void onExpiredSessionDetected(SessionInformationExpiredEvent event) throws IOException {
        respond(event.getRequest(), event.getResponse(), REASON_EXPIRED);
    }

    private void respond(HttpServletRequest request, HttpServletResponse response, String reason) throws IOException {
        if (!isPageNavigation(request)) {
            writeUnauthorized(response, "SESSION_EXPIRED", "세션이 만료되어 요청을 처리하지 않았습니다. 다시 로그인해주세요.");
            return;
        }
        String unsaved = HttpMethod.GET.matches(request.getMethod()) ? "" : "&unsaved=true";
        response.sendRedirect(request.getContextPath() + LOGIN_PATH + "?" + reason + "=true" + unsaved);
    }

    // 주소창 이동·링크·폼 제출은 브라우저가 Sec-Fetch-Mode: navigate를 보낸다. 이 헤더를 보내지 않는
    // 클라이언트는 JSON을 원한다고 밝힌 경우만 화면 이동이 아닌 것으로 본다.
    static boolean isPageNavigation(HttpServletRequest request) {
        String mode = request.getHeader("Sec-Fetch-Mode");
        if (mode != null) return NAVIGATE_MODE.equals(mode);
        String accept = request.getHeader("Accept");
        return accept == null || !accept.contains(MediaType.APPLICATION_JSON_VALUE);
    }

    // 관리자 JS(AdminUtils.parseJsonOrThrow)는 error 필드를 사용자에게 보여준다
    private static void writeUnauthorized(HttpServletResponse response, String code, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":\"" + code + "\",\"error\":\"" + message + "\"}");
    }
}
