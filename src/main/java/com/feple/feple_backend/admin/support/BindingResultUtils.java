package com.feple.feple_backend.admin.support;

import java.util.List;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

public final class BindingResultUtils {

    private BindingResultUtils() {}

    public static List<String> extractErrorMessages(BindingResult br) {
        return br.getAllErrors().stream()
                .map(BindingResultUtils::message)
                .toList();
    }

    public static String firstError(BindingResult br) {
        List<ObjectError> errors = br.getAllErrors();
        return errors.isEmpty() ? "" : message(errors.get(0));
    }

    // 형식 변환 실패(날짜 형식, 없는 선택지 등)의 기본 메시지는 Spring 예외 원문이라 칸 이름만 알려준다
    private static String message(ObjectError error) {
        if (error instanceof FieldError fieldError && fieldError.isBindingFailure()) {
            return "'" + fieldError.getField() + "' 칸의 형식이 올바르지 않습니다.";
        }
        return error.getDefaultMessage();
    }
}
