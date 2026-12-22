package com.feple.feple_backend.admin.auth;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/admin")
public class AdminLoginController {

    // 세션이 끝나서 온 경우 401로 응답해, 자동화 도구가 앞선 요청이 처리된 것으로 오해하지 않게 한다
    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String timeout,
                            @RequestParam(required = false) String expired,
                            HttpSession session, Model model, HttpServletResponse response) {
        if (timeout != null || expired != null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        }
        String loginError = (String) session.getAttribute(AdminLoginFailureHandler.SESSION_KEY);
        if (loginError != null) {
            model.addAttribute("loginError", loginError);
            session.removeAttribute(AdminLoginFailureHandler.SESSION_KEY);
        }
        return "admin/auth/login";
    }

    @GetMapping("/access-denied")
    public String accessDenied() {
        return "admin/auth/access-denied";
    }
}
