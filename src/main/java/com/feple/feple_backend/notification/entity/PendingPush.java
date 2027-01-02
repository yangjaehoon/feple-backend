package com.feple.feple_backend.notification.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** 00:00~09:00(KST) 사이 생성된 자동 FCM 푸시를 오전 9시까지 보관하는 대기열 항목 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(name = "pending_pushes")
public class PendingPush {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private NotificationType type;

    @Column(nullable = false, length = Notification.MAX_TITLE_LENGTH)
    private String title;

    @Column(nullable = false, length = Notification.MAX_BODY_LENGTH)
    private String body;

    @Column(length = Notification.MAX_TITLE_LENGTH)
    private String titleEn;

    @Column(length = Notification.MAX_BODY_LENGTH)
    private String bodyEn;

    @Column(length = 255)
    private String resourceId;

    @Column(length = 500)
    private String imageUrl;

    /** 저장된 알림과 공유하는 키 — {@link Notification#getPushKey()} 참고 */
    @Column(length = 36)
    private String pushKey;

    @ElementCollection
    @CollectionTable(name = "pending_push_recipients", joinColumns = @JoinColumn(name = "pending_push_id"))
    @Column(name = "user_id", nullable = false)
    @Builder.Default
    private List<Long> userIds = new ArrayList<>();

    @CreationTimestamp
    private LocalDateTime createdAt;
}
