-- 아티스트 DB에 아직 없는 팀(후보 아티스트)과 그 출연 기록. 서로 다른 페스티벌에 여러 번 나오면
-- 관리자가 정식 아티스트로 등록하고, 그때 쌓인 출연 기록을 라인업·타임테이블로 옮긴다.
-- 관리자 전용 데이터라 사용자 앱에는 노출하지 않는다.
--
-- registered_artist_id는 등록·병합 후 연결된 아티스트다. 아티스트 삭제를 막지 않도록 FK를 걸지 않는다.
CREATE TABLE `artist_candidate` (
    `id`                   BIGINT       NOT NULL AUTO_INCREMENT,
    `name`                 VARCHAR(200) NOT NULL,
    -- 대소문자·띄어쓰기를 지운 이름. 서로 다른 페스티벌의 일괄 입력이 동시에 같은 새 이름을 저장해도 후보가
    -- 하나만 생기도록 유니크로 막고, 애플리케이션은 INSERT ... ON DUPLICATE KEY로 만든다.
    -- 이미 정규화한 값이라 바이너리로 비교한다(기본 콜레이션은 é와 e 같은 다른 이름을 같게 본다).
    `name_key`             VARCHAR(200) COLLATE utf8mb4_bin NOT NULL,
    `name_en`              VARCHAR(200) NULL,
    -- 쉼표로 구분한 별명 (아티스트 등록 폼의 별명 칸과 같은 형식)
    `aliases`              VARCHAR(500) NULL,
    `status`               VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    `registered_artist_id` BIGINT       NULL,
    `created_at`           DATETIME(6)  NOT NULL,
    `updated_at`           DATETIME(6)  NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_artist_candidate_name_key` (`name_key`),
    KEY `idx_artist_candidate_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 출연 기록. 라인업으로 입력하면 시간이 없고(start_time NULL), 날짜 미정이면 performance_date도 NULL이다.
-- MySQL 유니크 키는 NULL을 서로 다른 값으로 보므로, 시간·날짜가 없는 기록의 중복은 애플리케이션이
-- 페스티벌 행을 잠근 뒤 확인한다. 유니크 키는 시간이 있는 기록의 동시 중복 저장을 막는다.
CREATE TABLE `candidate_appearance` (
    `id`                 BIGINT        NOT NULL AUTO_INCREMENT,
    `candidate_id`       BIGINT        NOT NULL,
    `festival_id`        BIGINT        NOT NULL,
    `performance_date`   DATE          NULL,
    `stage_name`         VARCHAR(255)  NULL,
    `start_time`         TIME          NULL,
    `end_time`           TIME          NULL,
    `end_time_estimated` TINYINT(1)    NOT NULL DEFAULT 0,
    `source_url`         VARCHAR(1000) NULL,
    `created_at`         DATETIME(6)   NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_candidate_appearance` (`candidate_id`, `festival_id`, `performance_date`, `start_time`),
    KEY `idx_candidate_appearance_festival` (`festival_id`),
    CONSTRAINT `fk_candidate_appearance_candidate` FOREIGN KEY (`candidate_id`)
        REFERENCES `artist_candidate` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_candidate_appearance_festival` FOREIGN KEY (`festival_id`)
        REFERENCES `festival` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
