-- 관리자가 입력한 정보의 출처와 검수 상태 (AdminReview). 사용자 앱에는 노출하지 않는다.
--
-- target_id는 target_type에 따라 서로 다른 테이블(artist/festival/artist_festival)을 가리키므로 FK를 걸지 않는다.
-- 대상이 지워지면 행이 남을 수 있지만, id는 재사용되지 않아 다른 대상에 잘못 붙지 않는다.
CREATE TABLE `admin_review` (
    `id`          BIGINT        NOT NULL AUTO_INCREMENT,
    `target_type` VARCHAR(20)   NOT NULL,
    `target_id`   BIGINT        NOT NULL,
    `status`      VARCHAR(20)   NULL,
    `source_url`  VARCHAR(1000) NULL,
    `memo`        VARCHAR(1000) NULL,
    `updated_at`  DATETIME(6)   NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_admin_review_target` (`target_type`, `target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
