package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.artistfestival.entity.LineupUpdate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.MultiValueMap;

/**
 * 라인업 그리드의 일괄 저장 폼. 출연일 하루가 한 행이고, 같은 아티스트가 여러 행을 가질 수 있다.
 *
 * <p>{@code @RequestParam List<String>} 대신 원본 파라미터 맵을 받는다 — 스프링은 값이 하나뿐인 파라미터를
 * 콤마로 쪼개므로, 행이 하나일 때 빈 날짜가 빈 목록이 되거나 콤마가 든 스테이지명이 둘로 나뉜다.
 */
record LineupGridForm(List<String> afIds, List<String> originalDates,
                      List<String> performanceDates, List<String> stageNames) {

    static LineupGridForm from(MultiValueMap<String, String> params) {
        return new LineupGridForm(values(params, "afIds"), values(params, "originalDates"),
                values(params, "performanceDates"), values(params, "stageNames"));
    }

    private static List<String> values(MultiValueMap<String, String> params, String name) {
        return params.getOrDefault(name, List.of());
    }

    // 네 필드는 화면의 행 순서에 의존하는 병렬 리스트이므로, 개수가 어긋나면 잘못된 행끼리
    // 짝지어져 데이터가 손상될 수 있다.
    boolean hasConsistentRows() {
        int rows = afIds.size();
        return rows > 0 && originalDates.size() == rows && performanceDates.size() == rows && stageNames.size() == rows;
    }

    /** 참여 정보 ID별 출연일 목록. */
    Map<Long, List<LineupUpdate>> toLineupUpdates() {
        Map<Long, List<LineupUpdate>> updates = new LinkedHashMap<>();
        for (int i = 0; i < afIds.size(); i++) {
            updates.computeIfAbsent(Long.valueOf(afIds.get(i)), id -> new ArrayList<>())
                    .add(new LineupUpdate(stageNames.get(i),
                            parseDate(performanceDates.get(i)), parseDate(originalDates.get(i))));
        }
        return updates;
    }

    private static LocalDate parseDate(String date) {
        return (date != null && !date.isBlank()) ? LocalDate.parse(date) : null;
    }
}
