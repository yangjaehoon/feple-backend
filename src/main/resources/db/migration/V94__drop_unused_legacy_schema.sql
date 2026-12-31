-- 2026-12-31 운영 스키마와 코드를 비교해 찾은, 애플리케이션이 더는 읽고 쓰지 않는 것들을 지운다.
-- 대부분 Flyway 이전(Hibernate ddl-auto 시절)에 운영에만 생긴 것이라 CI의 새 DB에는 없다 →
-- information_schema로 있을 때만 지운다(없는 대상을 직접 적으면 문장 자체가 실패해 PREPARE로 감싼다).
--
-- - festival.status            : 엔티티에 매핑이 없다. 운영 값은 PUBLISHED 1건, 나머지 NULL.
-- - notifications.reference_id : 엔티티에 매핑이 없다(referenceId는 festival/post/artist에서 계산). 운영 값 전부 NULL.
-- - artist_festival.performance_date : V86에서 artist_festival_day로 옮기고 안정화 후 지우기로 한 컬럼.
--                                      운영의 206건이 모두 artist_festival_day에 있는 것을 확인했다.
-- - artist_festival_seq        : ArtistFestival이 IDENTITY로 바뀌기 전 Hibernate 시퀀스 테이블.
-- - users의 oauth_id 단독 UNIQUE : (provider, oauth_id) UNIQUE가 따로 있다. 단독 제약은 다른 로그인 수단의
--                                  같은 oauth_id까지 막아 코드의 설계와 맞지 않는다. 운영 중복 0건.

-- ── 1. 컬럼 삭제 ─────────────────────────────────────────────────────────────
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'festival' AND COLUMN_NAME = 'status') > 0,
    'ALTER TABLE `festival` DROP COLUMN `status`',
    'DO 0'
);
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'reference_id') > 0,
    'ALTER TABLE `notifications` DROP COLUMN `reference_id`',
    'DO 0'
);
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'artist_festival' AND COLUMN_NAME = 'performance_date') > 0,
    'ALTER TABLE `artist_festival` DROP COLUMN `performance_date`',
    'DO 0'
);
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- ── 2. 옛 시퀀스 테이블 삭제 ────────────────────────────────────────────────────
DROP TABLE IF EXISTS `artist_festival_seq`;

-- ── 3. users.oauth_id 단독 UNIQUE 인덱스 삭제 ─────────────────────────────────────
-- 이름이 Hibernate가 만든 해시라 환경마다 다를 수 있어, 이름 대신 "oauth_id 한 컬럼만 가진 UNIQUE"로 찾는다.
-- 없으면 서브쿼리가 NULL이 돼 아무것도 하지 않는다.
SET @oauth_only_unique = (
    SELECT INDEX_NAME
      FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND NON_UNIQUE = 0
     GROUP BY INDEX_NAME
    HAVING COUNT(*) = 1 AND MAX(COLUMN_NAME) = 'oauth_id'
     LIMIT 1
);

SET @sql = IF(
    @oauth_only_unique IS NULL,
    'DO 0',
    CONCAT('ALTER TABLE `users` DROP INDEX `', @oauth_only_unique, '`')
);
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;
