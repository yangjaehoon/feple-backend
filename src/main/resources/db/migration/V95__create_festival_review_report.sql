-- 페스티벌 한줄 후기 신고. 후기는 festival_certification 행(rating·user_review)에 들어 있어
-- 신고 대상도 인증 행을 가리킨다. 다른 신고 테이블(user_report 등)과 같은 형태.
CREATE TABLE IF NOT EXISTS `festival_review_report` (
    `id`               BIGINT          NOT NULL AUTO_INCREMENT,
    `certification_id` BIGINT          NOT NULL,
    `reporter_id`      BIGINT          NOT NULL,
    `reason`           VARCHAR(255)    NOT NULL,
    `status`           VARCHAR(255)    NOT NULL DEFAULT 'PENDING',
    `detail`           VARCHAR(255)    NULL,
    `created_at`       DATETIME(6)     NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_frr_reporter_certification` (`reporter_id`, `certification_id`),
    KEY `idx_festival_review_report_status` (`status`),
    KEY `idx_festival_review_report_certification` (`certification_id`),
    CONSTRAINT `fk_frr_certification` FOREIGN KEY (`certification_id`) REFERENCES `festival_certification` (`id`),
    CONSTRAINT `fk_frr_reporter`      FOREIGN KEY (`reporter_id`)      REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
