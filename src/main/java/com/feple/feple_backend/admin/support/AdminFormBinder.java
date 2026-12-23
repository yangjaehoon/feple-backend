package com.feple.feple_backend.admin.support;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.convert.ConversionService;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindingResult;
import org.springframework.validation.Validator;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.WebDataBinder;

/**
 * 수정 폼에서 요청에 실린 칸만 바꾸기 위한 바인더.
 *
 * <p>{@code @ModelAttribute}는 빈 객체에 요청을 채우므로, 설명 한 줄만 보내도 나머지 칸이 비어
 * 필수값 오류가 난다. 여기서는 호출부가 현재 값으로 미리 채운 객체 위에 요청을 덮어쓰고, 어떤 칸을
 * 보냈는지 함께 돌려준다. 변환·검증은 Spring MVC와 같은 빈({@code mvcConversionService},
 * {@code mvcValidator})을 써서 {@code @DateTimeFormat}·검증 어노테이션이 그대로 동작한다.
 * 체크박스처럼 모두 끄면 아무것도 전송되지 않는 칸은 폼에 {@code _필드명} 표시를 넣어야 비울 수 있다.
 */
@Component
public class AdminFormBinder {

    private final ConversionService conversionService;
    private final Validator validator;

    public AdminFormBinder(@Qualifier("mvcConversionService") ConversionService conversionService,
                           @Qualifier("mvcValidator") Validator validator) {
        this.conversionService = conversionService;
        this.validator = validator;
    }

    /** 바인딩·검증 결과와, 요청이 실제로 보낸 칸(허용된 칸 중에서). */
    public record BoundForm(BindingResult bindingResult, Set<String> sentFields) {}

    /**
     * 요청에 실린 칸 중 allowedFields에 있는 것만 target에 덮어쓰고 검증한다.
     * 폼에 없는 속성(예: 포스터 키)은 요청에 실려 와도 바꾸지 않는다.
     */
    public BoundForm bindSentFields(Object target, String objectName, HttpServletRequest request,
                                    Set<String> allowedFields) {
        ServletRequestDataBinder binder = new ServletRequestDataBinder(target, objectName);
        binder.setAllowedFields(allowedFields.toArray(String[]::new));
        binder.setConversionService(conversionService);
        binder.setValidator(validator);
        binder.bind(request);
        binder.validate();
        return new BoundForm(binder.getBindingResult(), sentFields(request, allowedFields));
    }

    // 체크박스 표시(_genres)도 "그 칸을 보냈다"로 센다 — 모두 끈 체크박스를 비우려면 필요하다
    private static Set<String> sentFields(HttpServletRequest request, Set<String> allowedFields) {
        return Collections.list(request.getParameterNames()).stream()
                .map(AdminFormBinder::propertyName)
                .filter(allowedFields::contains)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String propertyName(String parameterName) {
        String name = parameterName.startsWith(WebDataBinder.DEFAULT_FIELD_MARKER_PREFIX)
                || parameterName.startsWith(WebDataBinder.DEFAULT_FIELD_DEFAULT_PREFIX)
                ? parameterName.substring(1) : parameterName;
        int nested = name.indexOf('[');
        return nested < 0 ? name : name.substring(0, nested);
    }
}
