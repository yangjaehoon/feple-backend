-- 관람 연령에 AGE_7·AGE_14를 추가(#141)한 뒤 운영에서 이 값으로 저장하면 실패했다.
-- 운영 DB는 Flyway 이전(Hibernate ddl-auto 시절) 스키마를 물려받아 V1과 다를 수 있다 — enum 컬럼에
-- 값 목록 CHECK 제약(age_restriction IN (...))이 남아 있거나 네이티브 ENUM일 수 있다. V5의 MODIFY COLUMN은
-- 타입만 바꾸고 테이블 CHECK 제약은 지우지 않는다. 두 경우 모두 고치고, 이미 VARCHAR인 환경(CI의 새 DB)에서는
-- 아무것도 바뀌지 않는다. 연령 값 검증은 애플리케이션의 AgeRestriction enum이 맡는다.

-- ── 1. age_restriction을 가리키는 CHECK 제약 삭제 ─────────────────────────────
-- CHECK 제약 목록(information_schema.CHECK_CONSTRAINTS)은 MySQL 8.0.16부터 있다. 없는 버전이면 CHECK를
-- 강제하지도 않으므로 건너뛴다(없는 테이블을 직접 적으면 문장 자체가 실패해 PREPARE로 감싼다).
SET @has_check_catalog = (
    SELECT COUNT(*)
    FROM information_schema.TABLES
    WHERE TABLE_SCHEMA = 'information_schema'
      AND TABLE_NAME   = 'CHECK_CONSTRAINTS'
);

SET @drop_age_checks = NULL;
SET @find_age_checks = IF(
    @has_check_catalog > 0,
    'SELECT GROUP_CONCAT(CONCAT(''DROP CHECK `'', cc.CONSTRAINT_NAME, ''`'') SEPARATOR '', '')
       INTO @drop_age_checks
       FROM information_schema.CHECK_CONSTRAINTS cc
       JOIN information_schema.TABLE_CONSTRAINTS tc
         ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA
        AND tc.CONSTRAINT_NAME   = cc.CONSTRAINT_NAME
      WHERE cc.CONSTRAINT_SCHEMA = DATABASE()
        AND tc.TABLE_NAME        = ''festival''
        AND tc.CONSTRAINT_TYPE   = ''CHECK''
        AND cc.CHECK_CLAUSE LIKE ''%age_restriction%''',
    'DO 0'
);
PREPARE s FROM @find_age_checks; EXECUTE s; DEALLOCATE PREPARE s;

SET @drop_age_checks_sql = IF(
    @drop_age_checks IS NULL,
    'DO 0',
    CONCAT('ALTER TABLE `festival` ', @drop_age_checks)
);
PREPARE s FROM @drop_age_checks_sql; EXECUTE s; DEALLOCATE PREPARE s;

-- ── 2. 네이티브 ENUM이어도 VARCHAR로(V5와 같은 정의라 이미 VARCHAR면 그대로) ──────────
ALTER TABLE festival MODIFY COLUMN age_restriction VARCHAR(20) DEFAULT 'ALL_AGES';
