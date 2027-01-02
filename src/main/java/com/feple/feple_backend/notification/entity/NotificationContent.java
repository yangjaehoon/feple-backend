package com.feple.feple_backend.notification.entity;

/** @param pushKey 함께 나가는 푸시와 공유하는 발송 단위 키 — {@link Notification#getPushKey()} 참고 */
public record NotificationContent(NotificationType type, String title, String body, String titleEn, String bodyEn,
                                  String pushKey) {
}
