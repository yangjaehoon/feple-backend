package com.feple.feple_backend.admin.festival;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** 한 페스티벌에서 채워지지 않은 정보. 목록의 "빠진 정보" 배지와 필터에 쓴다. */
public record FestivalCompleteness(Set<FestivalGap> gaps) {

    public boolean has(FestivalGap gap) {
        return gaps.contains(gap);
    }

    /** 화면 표시 순서(FestivalGap 선언 순서)로 정렬한 빠진 정보 */
    public List<FestivalGap> missing() {
        return Arrays.stream(FestivalGap.values()).filter(gaps::contains).toList();
    }
}
