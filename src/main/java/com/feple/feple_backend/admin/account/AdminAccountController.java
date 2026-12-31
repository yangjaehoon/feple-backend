package com.feple.feple_backend.admin.account;

import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.AdminActionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Slf4j
@Controller
@RequestMapping("/admin/accounts")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@RequiresSuperAdmin
@RequiredArgsConstructor
public class AdminAccountController {

    private final AdminAccountService accountService;
    private final AdminLogService adminLogService;

    @GetMapping
    public String list(Model model) {
        model.addAttribute("accounts", accountService.findAll());
        model.addAttribute("allPermissions", AdminPermission.values());
        model.addAttribute("allRoles", AdminRole.values());
        return "admin/account/list";
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("allPermissions", AdminPermission.values());
        model.addAttribute("allRoles", AdminRole.values());
        return "admin/account/form";
    }

    @PostMapping(consumes = "multipart/form-data")
    public String create(@ModelAttribute AdminAccountCreateRequestDto req,
                         RedirectAttributes redirectAttributes) {
        AdminActionUtils.tryAction(
                () -> {
                    AdminAccount account = accountService.create(req);
                    adminLogService.log(AdminAction.ADMIN_ACCOUNT_CREATE, "ADMIN_ACCOUNT", account.getId(), account.getUsername());
                },
                "관리자 계정이 생성되었습니다.",
                e -> log.error("관리자 계정 생성 중 오류 발생", e),
                "계정 생성 중 오류가 발생했습니다.",
                redirectAttributes);
        return "redirect:/admin/accounts";
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        return AdminActionUtils.tryRender(
                () -> {
                    model.addAttribute("account", accountService.findById(id));
                    model.addAttribute("allPermissions", AdminPermission.values());
                    model.addAttribute("allRoles", AdminRole.values());
                },
                "admin/account/form",
                e -> log.error("관리자 계정 편집 폼 조회 실패. id={}", id, e),
                "계정 정보를 불러오는 중 오류가 발생했습니다.",
                "redirect:/admin/accounts",
                redirectAttributes);
    }

    @PostMapping(value = "/{id}/update", consumes = "multipart/form-data")
    public String update(@PathVariable Long id,
                         @ModelAttribute AdminAccountUpdateRequestDto req,
                         RedirectAttributes redirectAttributes) {
        AdminActionUtils.tryAction(
                () -> {
                    AdminAccount before = accountService.findById(id);
                    String detail = buildUpdateLogDetail(before, req);
                    accountService.update(id, req);
                    adminLogService.log(AdminAction.ADMIN_ACCOUNT_UPDATE, "ADMIN_ACCOUNT", id, detail);
                },
                "관리자 계정이 수정되었습니다.",
                e -> log.error("관리자 계정 수정 중 오류 발생, id={}", id, e),
                "계정 수정 중 오류가 발생했습니다.",
                redirectAttributes);
        return "redirect:/admin/accounts";
    }

    // 권한 관리 화면의 감사로그는 표시이름이 아니라 실제 변경된 역할·권한을 남겨야 사고 조사 시
    // "누가 언제 SUPER_ADMIN을 부여받았는지" 추적할 수 있다.
    // 다른 관리자의 비밀번호를 새로 정하는 것은 계정을 넘겨받는 데 쓰일 수 있어 사실만 남긴다(값은 남기지 않음).
    private String buildUpdateLogDetail(AdminAccount before, AdminAccountUpdateRequestDto req) {
        String passwordChange = (req.password() != null && !req.password().isBlank()) ? " | 비밀번호 변경" : "";
        return before.getUsername()
                + " | role: " + before.getRole() + " → " + req.role()
                + " | permissions: " + before.getPermissions() + " → "
                + AdminAccountService.resolvePermissions(req.role(), req.readPermissions(), req.writePermissions())
                + passwordChange;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id,
                         Authentication auth,
                         RedirectAttributes redirectAttributes) {
        AdminActionUtils.tryAction(
                () -> {
                    AdminAccount account = accountService.delete(id, auth.getName());
                    adminLogService.log(AdminAction.ADMIN_ACCOUNT_DELETE, "ADMIN_ACCOUNT", id, account.getUsername());
                },
                "관리자 계정이 삭제되었습니다.",
                e -> log.error("관리자 계정 삭제 중 오류 발생, id={}", id, e),
                "계정 삭제 중 오류가 발생했습니다.",
                redirectAttributes);
        return "redirect:/admin/accounts";
    }

    @PostMapping("/{id}/toggle-enabled")
    public String toggleEnabled(@PathVariable Long id,
                                Authentication auth,
                                RedirectAttributes redirectAttributes) {
        AdminActionUtils.tryAction(
                () -> {
                    AdminAccount account = accountService.toggleEnabled(id, auth.getName());
                    String detail = account.getUsername() + " → " + (account.isEnabled() ? "활성" : "비활성");
                    adminLogService.log(AdminAction.ADMIN_ACCOUNT_TOGGLE, "ADMIN_ACCOUNT", id, detail);
                },
                "계정 활성화 상태가 변경되었습니다.",
                e -> log.error("관리자 계정 상태 변경 중 오류 발생, id={}", id, e),
                "계정 상태 변경 중 오류가 발생했습니다.",
                redirectAttributes);
        return "redirect:/admin/accounts";
    }
}
