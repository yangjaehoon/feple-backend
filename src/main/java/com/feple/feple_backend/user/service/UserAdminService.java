package com.feple.feple_backend.user.service;

import com.feple.feple_backend.user.dto.UserResponseDto;
import com.feple.feple_backend.user.entity.UserRole;
import java.util.List;
import org.springframework.data.domain.Page;

public interface UserAdminService {
    UserResponseDto getAdminUser(Long id);
    List<UserResponseDto> searchByNickname(String nickname);
    Page<UserResponseDto> getUsersPage(int page, int size, String keyword);
    Page<UserResponseDto> getUsersPageSortedByReports(int page, int size, String keyword);
    Page<UserResponseDto> getBannedUsersPage(int page, int size, String keyword);
    long getTotalCount();
    void bulkDeleteUsers(List<Long> ids);
    String adminDeleteUser(Long id);
    void hardDeleteUser(Long id);
    void updateUserRole(Long userId, UserRole role);
    void banUser(Long id, int days, String reason);
    void unbanUser(Long id);
    /** 나이 제한 계정이 다음 로그인부터 다시 가입하게 한다. */
    void liftAgeRestriction(Long id);
    List<UserResponseDto> getAllUsersForExport();
}
