-- 푸시를 탭했을 때 그 알림을 읽음 처리하기 위한 발송 단위 키.
-- 푸시 한 번은 여러 수신자에게 같은 내용으로 나가 수신자별 알림 id를 실을 수 없으므로, 같은 발송으로
-- 저장한 알림들과 푸시 데이터에 같은 키를 넣는다. 조회는 항상 user_id와 함께 하므로 기존 user_id 인덱스로 충분하다.
-- 이 컬럼이 생기기 전의 알림과 대기 중 푸시는 NULL로 남고, 탭해도 읽음 처리되지 않는다(기존 동작).
ALTER TABLE `notifications` ADD COLUMN `push_key` VARCHAR(36) NULL;
ALTER TABLE `pending_pushes` ADD COLUMN `push_key` VARCHAR(36) NULL;
