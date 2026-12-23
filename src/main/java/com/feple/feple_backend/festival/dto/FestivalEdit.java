package com.feple.feple_backend.festival.dto;

import java.util.Set;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

/**
 * 관리자 페스티벌 수정 — 폼이 보낸 칸(sentFields)과 그 값(values).
 *
 * <p>보내지 않은 칸은 서비스가 트랜잭션 안에서 새로 읽은 현재 값을 쓴다. 화면이 읽어 둔(캐시된) 값을
 * 통째로 다시 쓰면, 다른 칸을 동시에 고친 요청의 결과를 옛 값으로 되돌릴 수 있기 때문이다.
 * 포스터는 칸이 아니라 업로드 결과(values.posterKey)로만 바뀐다.
 */
public record FestivalEdit(FestivalRequestDto values, Set<String> sentFields) {

    public FestivalEdit {
        sentFields = Set.copyOf(sentFields);
    }

    /** current에 보낸 칸만 덮어써 돌려준다. */
    public FestivalRequestDto applyTo(FestivalRequestDto current) {
        BeanWrapper source = new BeanWrapperImpl(values);
        BeanWrapper target = new BeanWrapperImpl(current);
        sentFields.forEach(field -> target.setPropertyValue(field, source.getPropertyValue(field)));
        current.setPosterKey(values.getPosterKey());
        return current;
    }
}
