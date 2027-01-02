package com.feple.feple_backend.notification.controller;

import com.feple.feple_backend.notification.dto.NotificationDto;
import com.feple.feple_backend.notification.service.NotificationQueryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "알림", description = "알림 목록 조회·읽음 처리·삭제")
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationQueryService notificationQueryService;

    /** 내 알림 목록. typeGroup 허용값은 {@link NotificationQueryService#resolveTypeFilter} 참고 (null이면 전체) */
    @GetMapping
    public ResponseEntity<Page<NotificationDto>> getMyNotifications(
            @AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String typeGroup) {
        return ResponseEntity.ok(notificationQueryService.getMyNotifications(userId, PageRequest.of(page, size), typeGroup));
    }

    /** 읽지 않은 알림 수 */
    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Long>> getUnreadCount(
            @AuthenticationPrincipal Long userId) {
        return ResponseEntity.ok(Map.of("count", notificationQueryService.getUnreadCount(userId)));
    }

    /** 단건 읽음 처리 */
    @PatchMapping("/{id}/read")
    public ResponseEntity<Void> markRead(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        notificationQueryService.markRead(id, userId);
        return ResponseEntity.noContent().build();
    }

    /** 탭한 푸시에 해당하는 내 알림 읽음 처리. pushKey는 푸시 데이터로 받은 값 */
    @PatchMapping("/pushes/{pushKey}/read")
    public ResponseEntity<Void> markReadByPushKey(
            @PathVariable String pushKey,
            @AuthenticationPrincipal Long userId) {
        notificationQueryService.markReadByPushKey(pushKey, userId);
        return ResponseEntity.noContent().build();
    }

    /** 전체 읽음 처리 */
    @PatchMapping("/read-all")
    public ResponseEntity<Void> markAllRead(
            @AuthenticationPrincipal Long userId) {
        notificationQueryService.markAllRead(userId);
        return ResponseEntity.noContent().build();
    }

    /** 단건 삭제 */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteOne(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId) {
        notificationQueryService.deleteById(id, userId);
        return ResponseEntity.noContent().build();
    }

    /** 전체 삭제 */
    @DeleteMapping
    public ResponseEntity<Void> deleteAll(
            @AuthenticationPrincipal Long userId) {
        notificationQueryService.deleteAll(userId);
        return ResponseEntity.noContent().build();
    }
}
