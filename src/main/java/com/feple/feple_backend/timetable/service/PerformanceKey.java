package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 이미 등록된 공연인지 가리는 값. 같은 아티스트가 같은 날 다른 시간에 또 공연할 수 있으므로 시작 시간까지
 * 같아야 같은 공연이다. 아티스트 이름은 대소문자·띄어쓰기를 무시한다.
 */
public record PerformanceKey(LocalDate date, String artistName, LocalTime start) {

    public static PerformanceKey of(LocalDate date, String artistName, LocalTime start) {
        return new PerformanceKey(date, ArtistNameMatcher.normalize(artistName), start);
    }

    /** 등록된 공연들의 키. 같은 입력 안의 중복도 막을 수 있게 add가 되는 Set을 돌려준다. */
    static Set<PerformanceKey> of(Collection<TimetableEntry> entries) {
        return entries.stream()
                .map(entry -> of(entry.getFestivalDate(), entry.getArtistName(), entry.getStartTime()))
                .collect(Collectors.toCollection(HashSet::new));
    }
}
