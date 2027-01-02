package com.feple.feple_backend.user.repository;

import com.feple.feple_backend.user.entity.DevicePlatform;
import com.feple.feple_backend.user.entity.UserDeviceToken;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserDeviceTokenRepository extends JpaRepository<UserDeviceToken, Long> {

    @Query("SELECT t FROM UserDeviceToken t WHERE t.user.id = :userId AND t.token = :token")
    Optional<UserDeviceToken> findByUserIdAndToken(@Param("userId") Long userId, @Param("token") String token);

    @Query("SELECT t FROM UserDeviceToken t WHERE t.user.id = :userId")
    List<UserDeviceToken> findByUserId(@Param("userId") Long userId);

    /** 특정 유저 목록의 모든 토큰 조회 (FCM multicast용) */
    @Query("SELECT t.token FROM UserDeviceToken t WHERE t.user.id IN :userIds")
    List<String> findTokensByUserIds(@Param("userIds") List<Long> userIds);

    /** 언어 포함 토큰 조회 — 언어별 분기 푸시용 */
    @Query("SELECT t.token as token, t.language as language FROM UserDeviceToken t WHERE t.user.id IN :userIds")
    List<TokenLanguageProjection> findTokensWithLanguageByUserIds(@Param("userIds") List<Long> userIds);

    interface TokenLanguageProjection {
        String getToken();
        String getLanguage();
    }

    /** 배지를 지원하는 기기의 주인이 아직 읽지 않은 알림 수. 안 읽은 알림이 없으면 0으로 나온다. */
    @Query("SELECT t.token as token, COUNT(n.id) as unreadCount FROM UserDeviceToken t "
            + "LEFT JOIN Notification n ON n.user.id = t.user.id AND n.isRead = false "
            + "WHERE t.token IN :tokens AND t.platform = :platform AND t.supportsBadge = true GROUP BY t.token")
    List<TokenUnreadCountProjection> countUnreadForBadge(
            @Param("tokens") List<String> tokens, @Param("platform") DevicePlatform platform);

    interface TokenUnreadCountProjection {
        String getToken();
        long getUnreadCount();
    }

    @Modifying
    @Transactional
    @Query("DELETE FROM UserDeviceToken t WHERE t.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);

    @Modifying
    @Transactional
    @Query("DELETE FROM UserDeviceToken t WHERE t.user.id = :userId AND t.token = :token")
    void deleteByUserIdAndToken(@Param("userId") Long userId, @Param("token") String token);

    @Modifying
    @Transactional
    @Query("DELETE FROM UserDeviceToken t WHERE t.token = :token AND t.user.id != :userId")
    void deleteByTokenAndOtherUsers(@Param("token") String token, @Param("userId") Long userId);

    /** 재설치/토큰 로테이션으로 발급된 이전 토큰 정리 — 같은 유저·플랫폼에는 최신 토큰 하나만 남긴다 */
    @Modifying
    @Transactional
    @Query("DELETE FROM UserDeviceToken t WHERE t.user.id = :userId AND t.platform = :platform AND t.token != :token")
    void deleteByUserIdAndPlatformExceptToken(
            @Param("userId") Long userId, @Param("platform") DevicePlatform platform, @Param("token") String token);

    @Query("SELECT DISTINCT t.token FROM UserDeviceToken t")
    List<String> findAllTokens();

    // 심야 시간대 관리자 발송용 — 심야 알림 끄기를 켠 사용자의 기기는 뺀다
    @Query("SELECT DISTINCT t.token FROM UserDeviceToken t WHERE NOT EXISTS ("
            + "SELECT 1 FROM NotificationPreference p WHERE p.userId = t.user.id AND p.quietHoursEnabled = true)")
    List<String> findAllTokensExceptQuietHoursUsers();

    @Query("SELECT t.token FROM UserDeviceToken t WHERE t.user.id IN :userIds AND NOT EXISTS ("
            + "SELECT 1 FROM NotificationPreference p WHERE p.userId = t.user.id AND p.quietHoursEnabled = true)")
    List<String> findTokensByUserIdsExceptQuietHoursUsers(@Param("userIds") List<Long> userIds);

    @Modifying
    @Transactional
    @Query("DELETE FROM UserDeviceToken t WHERE t.token IN :tokens")
    void deleteByTokenIn(@Param("tokens") List<String> tokens);

    @Query("SELECT COUNT(DISTINCT t.user.id) FROM UserDeviceToken t")
    long countDistinctUsers();
}
