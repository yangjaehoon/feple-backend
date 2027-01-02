package com.feple.feple_backend.notification.service;

import com.feple.feple_backend.notification.entity.NotificationType;
import java.util.UUID;

/** @param pushKey 이 푸시와 함께 저장한 알림들이 공유하는 키. 앱이 푸시를 탭하면 이 키로 읽음 처리한다 */
public record PushMessage(String title, String body, String resourceId, NotificationType type, String imageUrl,
                          String pushKey) {

    /** 관리자 수동 발송 — 이동할 대상도 이미지도 없다 */
    public static PushMessage adminBroadcast(String title, String body) {
        return new PushMessage(title, body, null, NotificationType.ADMIN_BROADCAST, null, newPushKey());
    }

    static String newPushKey() {
        return UUID.randomUUID().toString();
    }
}
