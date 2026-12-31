package com.feple.feple_backend.admin.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 관리자 로그인 요청(POST /admin/login)을 비밀번호 검사 전에 가로채, 실패 횟수 제한으로 잠긴 IP·아이디면
 * 검사 없이 잠김 안내로 돌려보낸다. 잠금 판정과 안내는 {@link AdminLoginFailureHandler}가 맡는다.
 *
 * <p>스프링 빈으로 등록하지 않는다 — 빈이면 서블릿 필터로도 자동 등록돼 모든 요청에 한 번 더 돈다.
 * SecurityConfig의 관리자 체인에서 직접 만들어 UsernamePasswordAuthenticationFilter 앞에 둔다.
 */
public class AdminLoginLockoutFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/admin/login";

    private final AdminLoginFailureHandler failureHandler;

    public AdminLoginLockoutFilter(AdminLoginFailureHandler failureHandler) {
        this.failureHandler = failureHandler;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !HttpMethod.POST.matches(request.getMethod())
                || !(request.getContextPath() + LOGIN_PATH).equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (failureHandler.rejectIfLocked(request, response)) {
            return;
        }
        filterChain.doFilter(request, response);
    }
}
