package com.feple.feple_backend.admin.auth;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AdminLoginLockoutFilterTest {

    private final AdminLoginFailureHandler failureHandler = mock(AdminLoginFailureHandler.class);
    private final AdminLoginLockoutFilter filter = new AdminLoginLockoutFilter(failureHandler);
    private final FilterChain chain = mock(FilterChain.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void 잠긴_로그인_요청은_비밀번호_검사로_넘기지_않는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/login");
        given(failureHandler.rejectIfLocked(request, response)).willReturn(true);

        filter.doFilter(request, response, chain);

        then(chain).should(never()).doFilter(request, response);
    }

    @Test
    void 잠기지_않은_로그인_요청은_그대로_넘긴다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/login");
        given(failureHandler.rejectIfLocked(request, response)).willReturn(false);

        filter.doFilter(request, response, chain);

        then(chain).should().doFilter(request, response);
    }

    @Test
    void 로그인_화면_조회와_다른_관리자_요청은_확인하지_않는다() throws Exception {
        MockHttpServletRequest loginPage = new MockHttpServletRequest("GET", "/admin/login");
        MockHttpServletRequest otherPost = new MockHttpServletRequest("POST", "/admin/festivals");

        filter.doFilter(loginPage, response, chain);
        filter.doFilter(otherPost, response, chain);

        then(failureHandler).shouldHaveNoInteractions();
        then(chain).should().doFilter(loginPage, response);
        then(chain).should().doFilter(otherPost, response);
    }
}
