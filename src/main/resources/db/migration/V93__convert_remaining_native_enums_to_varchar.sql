-- 운영 DB에만 네이티브 MySQL ENUM으로 남은 컬럼 7개를 VARCHAR로 바꾼다.
-- 운영 DB는 Flyway 이전(Hibernate ddl-auto 시절) 스키마를 물려받아, V1에서 VARCHAR로 정의한 컬럼이
-- 실제로는 ENUM이었다. CI의 새 DB는 VARCHAR라 Java enum에 값을 추가해도 테스트는 통과하고, 운영에서만
-- 그 값의 저장이 실패한다(V63 신고 상태, V91 관람 연령과 같은 원인). 2026-12-31 운영 스키마와 비교해
-- 남은 7개를 찾았다. 지금 운영의 ENUM 값은 Java enum과 같아 기존 데이터는 그대로 문자열로 옮겨진다.
-- 이미 VARCHAR인 환경에서는 길이만 아래 값으로 맞춰진다(모든 값이 이 길이 안에 든다).
ALTER TABLE festival MODIFY COLUMN event_type VARCHAR(30) NULL DEFAULT 'FESTIVAL';
ALTER TABLE booth MODIFY COLUMN booth_type VARCHAR(30) NOT NULL;
ALTER TABLE festival_certification MODIFY COLUMN status VARCHAR(20) NOT NULL;
ALTER TABLE song_request MODIFY COLUMN status VARCHAR(20) NOT NULL;
ALTER TABLE post_report MODIFY COLUMN reason VARCHAR(30) NOT NULL;
ALTER TABLE comment_report MODIFY COLUMN reason VARCHAR(30) NOT NULL;
ALTER TABLE artist_photo_report MODIFY COLUMN reason VARCHAR(30) NOT NULL;
