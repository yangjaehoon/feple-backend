package com.feple.feple_backend.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import com.feple.feple_backend.admin.account.AdminAccount;
import com.feple.feple_backend.admin.account.AdminAccountRepository;
import com.feple.feple_backend.admin.account.AdminRole;
import io.awspring.cloud.s3.S3Template;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 관리자 로그인 실패 횟수 제한을 실제 보안 필터 체인으로 검증한다. 실패 처리기 단위 테스트만으로는
 * "잠긴 뒤에도 비밀번호 검사가 돌아 맞는 비밀번호면 로그인된다"는 체인 구성 결함을 잡지 못했다.
 *
 * <p>실패 횟수는 컨텍스트 공유 싱글턴 빈에 쌓이므로, 다른 테스트와 겹치지 않는 IP·아이디를 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminLoginLockoutSecurityTest {

    private static final String USERNAME = "lockout-test-admin";
    private static final String PASSWORD = "correct-Passw0rd!";
    private static final String CLIENT_IP = "203.0.113.77";
    private static final int MAX_FAILURES = 5;

    @Autowired MockMvc mockMvc;
    @Autowired AdminAccountRepository adminAccountRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @MockitoBean S3Template s3Template;

    @AfterEach
    void tearDown() {
        adminAccountRepository.findByUsername(USERNAME).ifPresent(adminAccountRepository::delete);
    }

    @Test
    void 실패_5회로_잠기면_맞는_비밀번호로도_로그인되지_않는다() throws Exception {
        adminAccountRepository.save(AdminAccount.builder()
                .username(USERNAME)
                .password(passwordEncoder.encode(PASSWORD))
                .role(AdminRole.SUPER_ADMIN)
                .build());

        // 잠기기 전에는 맞는 비밀번호로 로그인된다 — 계정·체인 구성이 올바르다는 대조군
        mockMvc.perform(login(PASSWORD)).andExpect(authenticated()).andExpect(redirectedUrl("/admin"));

        for (int i = 0; i < MAX_FAILURES; i++) {
            mockMvc.perform(login("wrong-Passw0rd!")).andExpect(unauthenticated());
        }

        mockMvc.perform(login(PASSWORD))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/admin/login"));
    }

    private static MockHttpServletRequestBuilder login(String password) {
        return post("/admin/login")
                .with(csrf())
                .with(request -> {
                    request.setRemoteAddr(CLIENT_IP);
                    return request;
                })
                .param("username", USERNAME)
                .param("password", password);
    }
}
