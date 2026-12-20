-- 관리자가 종료 시간을 입력하지 않으면 서버가 기본 공연 시간으로 계산해 end_time을 채운다(PerformanceTime).
-- 실제 공지된 시간과 구분해 관리자 화면에 "종료 추정"으로 표시하기 위한 값이다.
-- 기존 행은 모두 사람이 종료 시간을 입력한 것이므로 0이 맞다.
--
-- V1 baseline이 만드는 CI 테스트 DB와 운영 DB의 스키마가 다를 수 있어(baseline drift)
-- information_schema로 조건부 추가한다.

SET @col_exists = (SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'timetable_entry'
      AND column_name = 'end_time_estimated');
SET @add_sql = IF(@col_exists = 0,
    'ALTER TABLE `timetable_entry` ADD COLUMN `end_time_estimated` TINYINT(1) NOT NULL DEFAULT 0 AFTER `end_time`',
    'DO 0');
PREPARE stmt FROM @add_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
