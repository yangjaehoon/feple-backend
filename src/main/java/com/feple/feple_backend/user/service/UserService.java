package com.feple.feple_backend.user.service;

import com.feple.feple_backend.user.dto.NicknameAvailabilityResponse;
import com.feple.feple_backend.user.dto.UserResponseDto;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.entity.WithdrawalReason;
import java.time.LocalDate;
import org.springframework.web.multipart.MultipartFile;

public interface UserService {
    NicknameAvailabilityResponse checkNicknameAvailable(String nickname, Long excludeUserId);
    UserResponseDto getUser(Long id);
    void updateNickname(Long id, String nickname);
    void updateProfileImage(Long id, MultipartFile file);
    void updateBio(Long id, String bio);
    void recordBirthDate(Long id, LocalDate birthDate);
    void deleteUser(Long id, WithdrawalReason reason, String detail);
    /** 만 14세 미만으로 확인된 계정을 삭제하고, 다시 가입할 수 있는 날짜를 남긴다. */
    void restrictForAge(Long id, LocalDate rejoinAllowedFrom);
    Long currentUserId();
    UserResponseDto toUserDto(User user);
}
