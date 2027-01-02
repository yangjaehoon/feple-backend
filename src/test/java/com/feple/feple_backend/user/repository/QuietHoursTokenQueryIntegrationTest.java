package com.feple.feple_backend.user.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.notification.entity.NotificationPreference;
import com.feple.feple_backend.notification.repository.NotificationPreferenceRepository;
import com.feple.feple_backend.user.entity.DevicePlatform;
import com.feple.feple_backend.user.entity.DeviceTokenRegistration;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.entity.UserDeviceToken;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 심야 시간대 관리자 발송이 "심야 알림 끄기"를 켠 사용자의 기기만 빼는지 실제 쿼리로 확인한다. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class QuietHoursTokenQueryIntegrationTest {

    @Autowired UserRepository userRepository;
    @Autowired UserDeviceTokenRepository deviceTokenRepository;
    @Autowired NotificationPreferenceRepository preferenceRepository;

    @MockitoBean FileStorageService fileStorageService;

    @Test
    void 심야_알림_끄기를_켠_사용자의_기기만_빠진다() {
        User quiet = userWithToken("quiet-user", "quiet-token");
        User awake = userWithToken("awake-user", "awake-token");
        User noPreference = userWithToken("no-pref-user", "no-pref-token");
        preferenceRepository.save(NotificationPreference.builder().userId(quiet.getId()).quietHoursEnabled(true).build());
        preferenceRepository.save(NotificationPreference.defaultFor(awake.getId()));

        List<Long> targets = List.of(quiet.getId(), awake.getId(), noPreference.getId());

        assertThat(deviceTokenRepository.findTokensByUserIdsExceptQuietHoursUsers(targets))
                .containsExactlyInAnyOrder("awake-token", "no-pref-token");
        assertThat(deviceTokenRepository.findAllTokensExceptQuietHoursUsers())
                .contains("awake-token", "no-pref-token")
                .doesNotContain("quiet-token");
    }

    private User userWithToken(String oauthId, String token) {
        User user = userRepository.save(User.builder().oauthId(oauthId).nickname(oauthId).build());
        deviceTokenRepository.save(UserDeviceToken.of(user, new DeviceTokenRegistration(token, "ANDROID", "ko", false),
                DevicePlatform.ANDROID));
        return user;
    }
}
