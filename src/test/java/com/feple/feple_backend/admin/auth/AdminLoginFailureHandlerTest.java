package com.feple.feple_backend.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;

class AdminLoginFailureHandlerTest {

    private AdminLoginFailureHandler handler;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private HttpSession session;
    private AdminLogService adminLogService;

    @BeforeEach
    void setUp() {
        adminLogService = mock(AdminLogService.class);
        handler = new AdminLoginFailureHandler(adminLogService);
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        session = mock(HttpSession.class);
        given(request.getRemoteAddr()).willReturn("1.2.3.4");
        given(request.getSession()).willReturn(session);
        given(request.getContextPath()).willReturn("");
        given(request.getParameter("username")).willReturn("testadmin");
    }

    @Test
    void 일반_인증실패시_invalid_세션_설정후_리다이렉트() throws Exception {
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));

        verify(session).setAttribute(AdminLoginFailureHandler.SESSION_KEY, "invalid");
        verify(response).sendRedirect("/admin/login");
        verify(adminLogService).log(eq(AdminAction.LOGIN_FAILURE), eq("ADMIN_ACCOUNT"), isNull(), any());
    }

    @Test
    void 비활성_계정이어도_계정_열거_방지를_위해_invalid_세션_설정() throws Exception {
        handler.onAuthenticationFailure(request, response, new DisabledException("비활성 계정"));

        // 사용자에게는 항상 동일한 메시지를 보여준다 — "비활성화됨"을 그대로 노출하면
        // 아이디의 존재 여부(계정 상태)가 드러나는 계정 열거 공격에 악용될 수 있다.
        verify(session).setAttribute(AdminLoginFailureHandler.SESSION_KEY, "invalid");
        verify(response).sendRedirect("/admin/login");
        // 감사 로그에는 실제 사유("disabled")가 남아 관리자가 조사할 수 있어야 한다.
        verify(adminLogService).log(eq(AdminAction.LOGIN_FAILURE), eq("ADMIN_ACCOUNT"), isNull(),
                org.mockito.ArgumentMatchers.contains("disabled"));
    }

    @Test
    void 실패_5회_초과시_locked_세션_설정() throws Exception {
        for (int i = 0; i < 5; i++) {
            handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));
        }

        handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));

        verify(session).setAttribute(AdminLoginFailureHandler.SESSION_KEY, "locked");
    }

    @Test
    void 실패가_한도_미만이면_시도_전_확인을_통과한다() throws Exception {
        for (int i = 0; i < 4; i++) {
            handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));
        }

        assertThat(handler.rejectIfLocked(request, response)).isFalse();
    }

    // 실패 5회로 잠기면 다음 시도는 비밀번호 검사 전에 돌려보낸다 — 맞는 비밀번호여도 로그인되지 않는다
    @Test
    void 실패_5회로_잠기면_시도_전_확인에서_locked로_돌려보낸다() throws Exception {
        for (int i = 0; i < 5; i++) {
            handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));
        }

        assertThat(handler.rejectIfLocked(request, response)).isTrue();

        verify(session).setAttribute(AdminLoginFailureHandler.SESSION_KEY, "locked");
        verify(adminLogService).log(eq(AdminAction.LOGIN_FAILURE), eq("ADMIN_ACCOUNT"), isNull(),
                org.mockito.ArgumentMatchers.contains("locked(ip+username)"));
    }

    @Test
    void 다른_IP에서도_잠긴_아이디는_시도_전_확인에서_돌려보낸다() throws Exception {
        for (int i = 0; i < 5; i++) {
            given(request.getRemoteAddr()).willReturn("10.0.0." + i);
            handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));
        }
        given(request.getRemoteAddr()).willReturn("10.0.0.99");

        assertThat(handler.rejectIfLocked(request, response)).isTrue();
        verify(adminLogService).log(eq(AdminAction.LOGIN_FAILURE), eq("ADMIN_ACCOUNT"), isNull(),
                org.mockito.ArgumentMatchers.contains("locked(username)"));
    }

    @Test
    void IP를_바꿔가며_시도해도_동일_아이디면_5회_초과시_locked_세션_설정() throws Exception {
        for (int i = 0; i < 5; i++) {
            given(request.getRemoteAddr()).willReturn("10.0.0." + i);
            handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));
        }

        given(request.getRemoteAddr()).willReturn("10.0.0.99");
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));

        verify(session).setAttribute(AdminLoginFailureHandler.SESSION_KEY, "locked");
    }

    @Test
    void 아이디_미입력_요청은_서로_다른_IP끼리_잠금_버킷을_공유하지_않는다() throws Exception {
        given(request.getParameter("username")).willReturn(null);
        HttpSession otherSession = mock(HttpSession.class);
        HttpServletRequest otherClient = mock(HttpServletRequest.class);
        given(otherClient.getRemoteAddr()).willReturn("20.0.0.1");
        given(otherClient.getSession()).willReturn(otherSession);
        given(otherClient.getContextPath()).willReturn("");
        given(otherClient.getParameter("username")).willReturn(null);

        for (int i = 0; i < 5; i++) {
            given(request.getRemoteAddr()).willReturn("30.0.0." + i);
            handler.onAuthenticationFailure(request, response, new BadCredentialsException("잘못된 인증"));
        }

        HttpServletResponse otherResponse = mock(HttpServletResponse.class);
        handler.onAuthenticationFailure(otherClient, otherResponse, new BadCredentialsException("잘못된 인증"));

        // 아이디를 입력하지 않은 시도는 공유 키("")로 묶이지 않으므로, 무관한 다른 클라이언트는
        // 자신의 IP 기준 한도가 남아있는 한 영향을 받지 않아야 한다.
        verify(otherSession).setAttribute(AdminLoginFailureHandler.SESSION_KEY, "invalid");
    }
}
