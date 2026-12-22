package com.feple.feple_backend.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.web.session.SessionInformationExpiredEvent;

class AdminSessionEndHandlerTest {

    private final AdminSessionEndHandler handler = new AdminSessionEndHandler();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private static MockHttpServletRequest request(String method, String fetchMode) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/admin/festivals/1/timetable");
        if (fetchMode != null) request.addHeader("Sec-Fetch-Mode", fetchMode);
        return request;
    }

    private static MockHttpServletRequest withStaleSession(MockHttpServletRequest request) {
        request.setRequestedSessionId("old-session");
        request.setRequestedSessionIdValid(false);
        return request;
    }

    @Test
    void 세션이_끝난_뒤_보낸_저장_요청은_저장되지_않았다고_알린다() throws Exception {
        handler.onInvalidSessionDetected(request("POST", "navigate"), response);

        assertThat(response.getRedirectedUrl()).isEqualTo("/admin/login?timeout=true&unsaved=true");
    }

    @Test
    void 세션이_끝난_뒤_화면_이동은_만료_이유만_붙인다() throws Exception {
        handler.commence(withStaleSession(request("GET", "navigate")), response,
                new InsufficientAuthenticationException("x"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/admin/login?timeout=true");
    }

    @Test
    void 로그인한_적_없으면_로그인_화면으로_보낸다() throws Exception {
        handler.commence(request("GET", null), response, new InsufficientAuthenticationException("x"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/admin/login");
    }

    @Test
    void 화면_이동이_아닌_요청은_401과_JSON으로_알린다() throws Exception {
        handler.onInvalidSessionDetected(request("POST", "cors"), response);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("SESSION_EXPIRED", "다시 로그인");
    }

    @Test
    void 다른_기기_로그인으로_끝난_세션은_expired로_보낸다() throws Exception {
        MockHttpServletRequest request = request("POST", "navigate");
        SessionInformation info = new SessionInformation("admin", "s1", new java.util.Date());

        handler.onExpiredSessionDetected(new SessionInformationExpiredEvent(info, request, response));

        assertThat(response.getRedirectedUrl()).isEqualTo("/admin/login?expired=true&unsaved=true");
    }

    @Test
    void 헤더가_없으면_JSON을_원한다고_밝힌_경우만_화면_이동이_아니다() {
        MockHttpServletRequest json = request("GET", null);
        json.addHeader("Accept", "application/json");

        assertThat(AdminSessionEndHandler.isPageNavigation(request("GET", null))).isTrue();
        assertThat(AdminSessionEndHandler.isPageNavigation(json)).isFalse();
    }
}
