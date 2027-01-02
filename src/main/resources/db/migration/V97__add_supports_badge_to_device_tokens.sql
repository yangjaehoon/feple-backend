-- 푸시로 앱 아이콘 숫자를 보내도 되는 기기인지. 숫자를 지우는 코드가 없는 옛 iOS 앱에 보내면
-- 알림을 모두 읽어도 숫자가 계속 남는다. 앱이 기기를 등록할 때 알려 준 경우에만 1이 된다.
ALTER TABLE `user_device_tokens` ADD COLUMN `supports_badge` TINYINT(1) NOT NULL DEFAULT 0;
