package com.feple.feple_backend.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.feple.feple_backend.notification.entity.NotificationType;
import com.feple.feple_backend.user.service.DeviceTokenService;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.SendResponse;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class FcmPushServiceTest {

    @Mock DeviceTokenService deviceTokenService;
    @Mock FirebaseMessaging messaging;

    @InjectMocks FcmPushService service;

    @Test
    void sendMulticast_토큰_비어있으면_아무것도_안함() {
        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class)) {
            service.sendMulticast(List.of(), PushMessage.adminBroadcast("제목", "내용"));

            appMock.verifyNoInteractions();
        }
    }

    @Test
    void sendMulticast_Firebase_미초기화면_생략() {
        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of());

            service.sendMulticast(List.of("token1"), PushMessage.adminBroadcast("제목", "내용"));

            verify(deviceTokenService, never()).deleteStaleTokens(any());
        }
    }

    @Test
    void sendMulticast_정상발송() throws Exception {
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of());
        given(messaging.sendEach(anyList())).willReturn(response);

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            service.sendMulticast(List.of("token1"), PushMessage.adminBroadcast("제목", "내용"));

            verify(deviceTokenService, never()).deleteStaleTokens(any());
        }
    }

    @Test
    void sendMulticast_실패토큰_UNREGISTERED면_삭제() throws Exception {
        FirebaseMessagingException ex = mock(FirebaseMessagingException.class);
        given(ex.getMessagingErrorCode()).willReturn(MessagingErrorCode.UNREGISTERED);
        SendResponse failed = mock(SendResponse.class);
        given(failed.isSuccessful()).willReturn(false);
        given(failed.getException()).willReturn(ex);
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of(failed));
        given(messaging.sendEach(anyList())).willReturn(response);

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            service.sendMulticast(List.of("stale-token"), PushMessage.adminBroadcast("제목", "내용"));

            verify(deviceTokenService).deleteStaleTokens(List.of("stale-token"));
        }
    }

    @Test
    void sendMulticast_실패토큰_원인이_다르면_삭제안함() throws Exception {
        FirebaseMessagingException ex = mock(FirebaseMessagingException.class);
        given(ex.getMessagingErrorCode()).willReturn(MessagingErrorCode.INTERNAL);
        SendResponse failed = mock(SendResponse.class);
        given(failed.isSuccessful()).willReturn(false);
        given(failed.getException()).willReturn(ex);
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of(failed));
        given(messaging.sendEach(anyList())).willReturn(response);

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            service.sendMulticast(List.of("other-fail-token"), PushMessage.adminBroadcast("제목", "내용"));

            verify(deviceTokenService, never()).deleteStaleTokens(any());
        }
    }

    @Test
    void sendMulticast_실패토큰_에러코드_미분류면_삭제안함() throws Exception {
        FirebaseMessagingException ex = mock(FirebaseMessagingException.class);
        given(ex.getMessagingErrorCode()).willReturn(null);
        SendResponse failed = mock(SendResponse.class);
        given(failed.isSuccessful()).willReturn(false);
        given(failed.getException()).willReturn(ex);
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of(failed));
        given(messaging.sendEach(anyList())).willReturn(response);

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            service.sendMulticast(List.of("unclassified-fail-token"), PushMessage.adminBroadcast("제목", "내용"));

            verify(deviceTokenService, never()).deleteStaleTokens(any());
        }
    }

    @Test
    void sendMulticast_발송중_예외발생시_전파되지않음() throws Exception {
        given(messaging.sendEach(anyList()))
                .willThrow(mock(FirebaseMessagingException.class));

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            assertThatCode(() -> service.sendMulticast(List.of("token1"), PushMessage.adminBroadcast("제목", "내용")))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void sendMulticast_PushMessage_기반_발송() throws Exception {
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of());
        given(messaging.sendEach(anyList())).willReturn(response);
        PushMessage message = new PushMessage("제목", "내용", "10", NotificationType.NEW_COMMENT, null, "push-key");

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            service.sendMulticast(List.of("token1"), message);

            verify(messaging).sendEach(anyList());
        }
    }

    @Test
    void sendMulticast_imageUrl_있어도_정상_발송된다() throws Exception {
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of());
        given(messaging.sendEach(anyList())).willReturn(response);
        PushMessage message = new PushMessage(
                "제목", "내용", "10", NotificationType.NEW_FESTIVAL, "https://cdn.feple.com/poster.jpg", "push-key");

        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            assertThatCode(() -> service.sendMulticast(List.of("token1"), message))
                    .doesNotThrowAnyException();

            verify(messaging).sendEach(anyList());
        }
    }

    @Test
    void 푸시_데이터에_이동_대상과_읽음_처리용_키를_담는다() {
        PushMessage message = new PushMessage("제목", "내용", "10", NotificationType.NEW_COMMENT, null, "push-key");

        assertThat(FcmPushService.buildData(message)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "type", "NEW_COMMENT", "linkId", "10", "festivalId", "10", "pushKey", "push-key"));
    }

    @Test
    void 키가_없는_옛_대기_푸시도_빈_값으로_보낸다() {
        PushMessage message = new PushMessage("제목", "내용", null, NotificationType.NEW_FESTIVAL, null, null);

        assertThat(FcmPushService.buildData(message)).containsEntry("pushKey", "").containsEntry("linkId", "");
    }

    // ── iOS 앱 아이콘 배지 ────────────────────────────────────────────────

    @Test
    void iOS_기기에는_받는_사람의_안_읽은_알림_수를_배지로_보낸다() throws Exception {
        given(deviceTokenService.getIosUnreadCounts(List.of("ios-a", "android", "ios-b")))
                .willReturn(Map.of("ios-a", 3, "ios-b", 7));

        List<Message> sent = sendAndCapture(List.of("ios-a", "android", "ios-b"));

        assertThat(sent).extracting(m -> ReflectionTestUtils.getField(m, "token"))
                .containsExactly("ios-a", "android", "ios-b");
        assertThat(sent).extracting(FcmPushServiceTest::badgeOf).containsExactly(3, null, 7);
    }

    @Test
    void 안_읽은_알림_수를_못_읽어도_배지_없이_보낸다() throws Exception {
        given(deviceTokenService.getIosUnreadCounts(anyList())).willThrow(new IllegalStateException("조회 실패"));

        List<Message> sent = sendAndCapture(List.of("ios-a"));

        assertThat(sent).extracting(FcmPushServiceTest::badgeOf).containsExactly((Object) null);
    }

    private List<Message> sendAndCapture(List<String> tokens) throws Exception {
        BatchResponse response = mock(BatchResponse.class);
        given(response.getResponses()).willReturn(List.of());
        given(messaging.sendEach(anyList())).willReturn(response);
        try (MockedStatic<FirebaseApp> appMock = mockStatic(FirebaseApp.class);
                MockedStatic<FirebaseMessaging> messagingMock = mockStatic(FirebaseMessaging.class)) {
            appMock.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            messagingMock.when(FirebaseMessaging::getInstance).thenReturn(messaging);

            service.sendMulticast(tokens, PushMessage.adminBroadcast("제목", "내용"));
        }
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Message>> captor = ArgumentCaptor.forClass(List.class);
        verify(messaging).sendEach(captor.capture());
        return captor.getValue();
    }

    // Message는 값을 읽는 공개 메서드가 없다
    private static Object badgeOf(Message message) {
        Object apnsConfig = Objects.requireNonNull(ReflectionTestUtils.getField(message, "apnsConfig"));
        Map<?, ?> payload = (Map<?, ?>) Objects.requireNonNull(ReflectionTestUtils.getField(apnsConfig, "payload"));
        return ((Map<?, ?>) payload.get("aps")).get("badge");
    }
}
