package com.feple.feple_backend.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "notification_preferences")
public class NotificationPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(nullable = false) @Builder.Default private boolean certEnabled = true;
    @Column(nullable = false) @Builder.Default private boolean commentEnabled = true;
    @Column(nullable = false) @Builder.Default private boolean festivalEnabled = true;
    @Column(nullable = false) @Builder.Default private boolean songRequestEnabled = true;
    @Column(nullable = false) @Builder.Default private boolean quietHoursEnabled = false;

    // 심야 알림 끄기 시간대(한국 시간). 앱 설정 화면 문구(notif_quiet_hours)와 같아야 한다.
    private static final LocalTime QUIET_HOURS_START = LocalTime.MIDNIGHT;
    private static final LocalTime QUIET_HOURS_END = LocalTime.of(7, 0);

    /** 심야 알림 끄기를 켠 사용자에게 지금 푸시를 보내지 않는 시간대인지. 자동 알림과 관리자 발송이 함께 쓴다. */
    public static boolean isQuietTime(LocalTime now) {
        return !now.isBefore(QUIET_HOURS_START) && now.isBefore(QUIET_HOURS_END);
    }

    public static NotificationPreference defaultFor(Long userId) {
        return NotificationPreference.builder().userId(userId).build();
    }

    public void update(NotificationPreferenceFields fields) {
        this.certEnabled = fields.certEnabled();
        this.commentEnabled = fields.commentEnabled();
        this.festivalEnabled = fields.festivalEnabled();
        this.songRequestEnabled = fields.songRequestEnabled();
        this.quietHoursEnabled = fields.quietHoursEnabled();
    }

    public boolean isEnabledFor(NotificationType type) {
        return switch (type.getCategory()) {
            case CERTIFICATION -> certEnabled;
            case COMMENT -> commentEnabled;
            case FESTIVAL -> festivalEnabled;
            case SONG_REQUEST -> songRequestEnabled;
            case ALWAYS_ENABLED -> true;
        };
    }
}
