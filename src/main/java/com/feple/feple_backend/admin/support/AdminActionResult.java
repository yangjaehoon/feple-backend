package com.feple.feple_backend.admin.support;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 가장 최근 관리자 작업의 결과. 알림 문구를 닫거나 다른 화면으로 옮겨도 사이드바에서 다시 확인할 수 있게
 * 세션에 보관한다({@link AdminActionResultInterceptor}).
 *
 * @param status success 또는 error. 화면에는 data-status 속성으로도 실린다.
 */
public record AdminActionResult(String status, String message, LocalDateTime at) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String SUCCESS = "success";
    public static final String ERROR = "error";
    /** 여러 줄 중 일부만 실패 */
    public static final String PARTIAL = "partial";
    /** 일괄 입력 미리보기 — 아무것도 저장하지 않았다 */
    public static final String PREVIEW = "preview";

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public String statusLabel() {
        if (SUCCESS.equals(status)) return "성공";
        if (PREVIEW.equals(status)) return "미리보기(저장 안 함)";
        return PARTIAL.equals(status) ? "일부 실패" : "실패";
    }

    public String timeText() {
        return at.format(TIME_FORMAT);
    }
}
