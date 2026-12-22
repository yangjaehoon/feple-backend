-- 타임테이블 "한 번에 입력"으로 저장한 공연에 그 입력 시각을 남긴다.
-- 같은 시각의 공연이 한 입력 건이라, 잘못 넣은 입력 건을 통째로 지울 수 있다. 직접 추가한 공연은 NULL이다.
ALTER TABLE timetable_entry ADD COLUMN input_batch_at DATETIME(6) NULL;
CREATE INDEX idx_timetable_entry_input_batch ON timetable_entry (festival_id, input_batch_at);
