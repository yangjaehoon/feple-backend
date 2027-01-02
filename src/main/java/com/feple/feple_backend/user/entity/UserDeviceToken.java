package com.feple.feple_backend.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "user_device_tokens",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "token"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserDeviceToken {

    // 언어 미지정/빈 값 시 기본값 — 이 클래스가 유일한 출처: 호출부(DeviceTokenService/컨트롤러)는
    // 별도로 기본값을 채우지 않고 원본 값을 그대로 넘긴다.
    private static final String DEFAULT_LANGUAGE = "ko";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 512)
    private String token;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private DevicePlatform platform;

    @Column(length = 10, nullable = false)
    private String language = DEFAULT_LANGUAGE;

    /**
     * 앱 아이콘 숫자를 푸시로 보내도 되는지. 숫자를 스스로 지우지 못하는 옛 앱은 이 값을 보내지 않아 false로 남는다 —
     * 그런 앱에 보내면 알림을 모두 읽어도 숫자가 지워지지 않는다.
     */
    @Column(nullable = false)
    private boolean supportsBadge;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    public static UserDeviceToken of(User user, DeviceTokenRegistration registration, DevicePlatform platform) {
        UserDeviceToken deviceToken = new UserDeviceToken();
        deviceToken.user = user;
        deviceToken.token = registration.token();
        deviceToken.platform = platform;
        deviceToken.updateFrom(registration);
        return deviceToken;
    }

    /** 같은 기기가 다시 등록할 때 바뀔 수 있는 값을 반영한다. 언어를 안 보내면 기존 값을 유지한다. */
    public void updateFrom(DeviceTokenRegistration registration) {
        String newLanguage = registration.language();
        if (newLanguage != null && !newLanguage.isBlank()) {
            this.language = newLanguage;
        }
        this.supportsBadge = registration.supportsBadge();
    }
}
