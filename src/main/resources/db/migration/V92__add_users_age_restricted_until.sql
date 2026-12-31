-- 만 14세 미만으로 막힌 계정이 다시 가입할 수 있는 날짜.
-- 생년월일 대신 만 14세가 되는 달의 다음 달 1일(이미 1일이면 그날)만 남긴다.
-- NULL이면 이 컬럼 도입 전에 막힌 계정이라 관리자가 해제하기 전까지 계속 막힌다.
ALTER TABLE users ADD COLUMN age_restricted_until DATE NULL;
