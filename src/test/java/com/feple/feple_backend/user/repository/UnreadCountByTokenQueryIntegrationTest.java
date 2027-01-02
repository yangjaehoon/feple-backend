package com.feple.feple_backend.user.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.notification.entity.Notification;
import com.feple.feple_backend.notification.entity.NotificationContent;
import com.feple.feple_backend.notification.entity.NotificationType;
import com.feple.feple_backend.notification.repository.NotificationRepository;
import com.feple.feple_backend.user.entity.DevicePlatform;
import com.feple.feple_backend.user.entity.DeviceTokenRegistration;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.entity.UserDeviceToken;
import com.feple.feple_backend.user.service.DeviceTokenService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 앱 아이콘 배지로 보낼 안 읽은 알림 수가 기기 주인별로 맞게 세어지는지 실제 쿼리로 확인한다. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UnreadCountByTokenQueryIntegrationTest {

    @Autowired UserRepository userRepository;
    @Autowired UserDeviceTokenRepository deviceTokenRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired DeviceTokenService deviceTokenService;

    @MockitoBean FileStorageService fileStorageService;

    @Test
    void iOS_기기_주인의_안_읽은_알림만_센다() {
        User busy = userWithToken("busy-user", "busy-ios", DevicePlatform.IOS);
        User allRead = userWithToken("read-user", "read-ios", DevicePlatform.IOS);
        User android = userWithToken("android-user", "android-token", DevicePlatform.ANDROID);
        saveNotification(busy, false);
        saveNotification(busy, false);
        saveNotification(busy, true);
        saveNotification(allRead, true);
        saveNotification(android, false);

        assertThat(deviceTokenService.getIosUnreadCounts(List.of("busy-ios", "read-ios", "android-token")))
                .isEqualTo(Map.of("busy-ios", 2, "read-ios", 0));
    }

    private void saveNotification(User user, boolean read) {
        Notification notification = Notification.of(user,
                new NotificationContent(NotificationType.ADMIN_BROADCAST, "제목", "내용", null, null, null));
        if (read) notification.markRead();
        notificationRepository.save(notification);
    }

    private User userWithToken(String oauthId, String token, DevicePlatform platform) {
        User user = userRepository.save(User.builder().oauthId(oauthId).nickname(oauthId).build());
        deviceTokenRepository.save(
                UserDeviceToken.of(user, new DeviceTokenRegistration(token, platform.name(), "ko"), platform));
        return user;
    }
}
