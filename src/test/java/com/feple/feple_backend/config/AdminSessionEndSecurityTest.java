package com.feple.feple_backend.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.awspring.cloud.s3.S3Template;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 관리자 세션이 없거나 끝났을 때의 응답을 실제 보안 필터 체인으로 검증한다. 핸들러 단위 테스트로는
 * 로그인 화면 허용 규칙(formLogin().permitAll()이 쿼리까지 정확히 비교하는 문제) 같은 설정 결함을 잡지 못한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminSessionEndSecurityTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    S3Template s3Template;

    @Test
    void 만료_안내가_붙은_로그인_화면은_로그인_없이_401로_열린다() throws Exception {
        mockMvc.perform(get("/admin/login").param("timeout", "true").param("unsaved", "true"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("저장되지 않았습니다")));
        mockMvc.perform(get("/admin/login").param("expired", "true"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 로그인하지_않은_화면_이동은_로그인_화면으로_보낸다() throws Exception {
        mockMvc.perform(get("/admin/festivals").header("Sec-Fetch-Mode", "navigate"))
                .andExpect(redirectedUrl("/admin/login"));
    }

    @Test
    void 로그인하지_않은_fetch_요청은_401_JSON을_받는다() throws Exception {
        mockMvc.perform(get("/admin/festivals").header("Sec-Fetch-Mode", "cors"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("LOGIN_REQUIRED")));
    }

    @Test
    void 만료된_세션으로_보낸_저장_요청은_저장되지_않았다고_알린다() throws Exception {
        mockMvc.perform(post("/admin/festivals/1/timetable").with(csrf())
                        .header("Sec-Fetch-Mode", "navigate")
                        .with(request -> {
                            request.setRequestedSessionId("old-session");
                            request.setRequestedSessionIdValid(false);
                            return request;
                        }))
                .andExpect(redirectedUrl("/admin/login?timeout=true&unsaved=true"));
    }
}
