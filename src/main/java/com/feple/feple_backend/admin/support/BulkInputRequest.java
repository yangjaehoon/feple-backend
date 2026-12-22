package com.feple.feple_backend.admin.support;

import com.feple.feple_backend.admin.support.BulkOutcome.Field;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 일괄 입력 폼 하나를 제출한 내용. 미리보기 뒤 "이대로 저장"으로 같은 값을 다시 보내고, 입력칸을 다시 채우는 데 쓴다.
 *
 * @param formId    화면의 폼 id — 결과를 그 폼 위에 보여주고 그 폼의 입력칸을 다시 채운다
 * @param textParam 여러 줄 입력칸의 이름 — 저장 뒤에는 이 칸에 실패한 줄만 다시 채운다
 * @param preview   "미리보기" 버튼으로 제출했는지
 * @param action    제출한 주소("이대로 저장"이 다시 보낼 곳)
 * @param fields    제출한 값(미리보기 표시·CSRF 토큰 제외)
 */
public record BulkInputRequest(String formId, String textParam, boolean preview, String action, List<Field> fields) {

    public static final String PREVIEW_PARAM = "preview";
    private static final Set<String> NOT_RESENT = Set.of(PREVIEW_PARAM, "_csrf");

    public BulkInputRequest {
        fields = List.copyOf(fields);
    }

    public static BulkInputRequest from(HttpServletRequest request, String formId, String textParam) {
        List<Field> fields = new ArrayList<>();
        request.getParameterMap().forEach((name, values) -> {
            if (NOT_RESENT.contains(name)) return;
            for (String value : values) fields.add(new Field(name, value));
        });
        return new BulkInputRequest(formId, textParam, Boolean.parseBoolean(request.getParameter(PREVIEW_PARAM)),
                request.getRequestURI(), fields);
    }

    /** 여러 줄 입력칸만 text로 바꾼 값 */
    List<Field> fieldsWithText(String text) {
        return fields.stream()
                .map(field -> field.name().equals(textParam) ? new Field(field.name(), text) : field)
                .toList();
    }
}
