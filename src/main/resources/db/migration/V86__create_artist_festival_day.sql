-- 한 아티스트가 같은 페스티벌에 여러 날 출연하는 경우를 위해 출연일을 하위 테이블로 분리한다.
-- artist_festival은 계속 (아티스트, 페스티벌)당 한 행이라 셋리스트 FK·공동 출연자 집계는 그대로다.
--
-- artist_festival.performance_date는 이제 애플리케이션이 읽고 쓰지 않는다. 문제가 생겼을 때 이전
-- 버전으로 되돌릴 수 있도록 이번에는 남겨두고, 안정화 후 별도 마이그레이션으로 제거한다.
CREATE TABLE `artist_festival_day` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT,
    `artist_festival_id` BIGINT       NOT NULL,
    `performance_date`   DATE         NOT NULL,
    `stage_name`         VARCHAR(255) NULL,
    -- 타임테이블 저장으로 자동 등록된 날짜면 1 — 그 날짜의 공연이 모두 사라지면 함께 정리된다
    `from_timetable`     TINYINT(1)   NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_afd_artist_festival_date` (`artist_festival_id`, `performance_date`),
    CONSTRAINT `fk_afd_artist_festival` FOREIGN KEY (`artist_festival_id`)
        REFERENCES `artist_festival` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 1) 기존 참여 날짜
INSERT INTO `artist_festival_day` (`artist_festival_id`, `performance_date`, `stage_name`)
SELECT `id`, `performance_date`, NULLIF(TRIM(`stage_name`), '')
FROM `artist_festival`
WHERE `performance_date` IS NOT NULL;

-- 2) 타임테이블에만 남아 있는 날짜 — 기존 구조에서는 마지막에 저장한 날짜만 남고 나머지가 유실됐다.
-- 이름 비교는 Java의 equals와 같게(대소문자·공백 구분) 하고, 운영 테이블의 콜레이션이 서로 달라도
-- "Illegal mix of collations"로 실패하지 않도록 양쪽을 명시적으로 맞춘다.
INSERT INTO `artist_festival_day` (`artist_festival_id`, `performance_date`, `stage_name`, `from_timetable`)
SELECT af.`id`,
       te.`festival_date`,
       MIN(NULLIF(COALESCE(CONVERT(s.`name` USING utf8mb4) COLLATE utf8mb4_bin,
                           CONVERT(te.`stage_name` USING utf8mb4) COLLATE utf8mb4_bin), '')),
       1
FROM `artist_festival` af
JOIN `artist` a ON a.`id` = af.`artist_id`
JOIN `timetable_entry` te ON te.`festival_id` = af.`festival_id`
LEFT JOIN `artist` ta ON ta.`id` = te.`artist_id`
LEFT JOIN `stage` s ON s.`id` = te.`stage_id`
WHERE (
        COALESCE(CONVERT(ta.`name` USING utf8mb4) COLLATE utf8mb4_bin,
                 CONVERT(te.`artist_name` USING utf8mb4) COLLATE utf8mb4_bin)
            = CONVERT(a.`name` USING utf8mb4) COLLATE utf8mb4_bin
        -- 크루 공연의 멤버로 출연하는 날짜
        OR EXISTS (SELECT 1 FROM `timetable_entry_member` tem
                   WHERE tem.`entry_id` = te.`id` AND tem.`artist_id` = af.`artist_id`)
      )
  -- 공지/운영 항목(스테이지명이 확성기 이모지 U+1F4E2)은 공연이 아니다
  AND COALESCE(CONVERT(te.`stage_name` USING utf8mb4) COLLATE utf8mb4_bin, '')
        <> CONVERT(_utf8mb4 0xF09F93A2 USING utf8mb4) COLLATE utf8mb4_bin
  AND NOT EXISTS (SELECT 1 FROM `artist_festival_day` d
                  WHERE d.`artist_festival_id` = af.`id` AND d.`performance_date` = te.`festival_date`)
GROUP BY af.`id`, te.`festival_date`;
