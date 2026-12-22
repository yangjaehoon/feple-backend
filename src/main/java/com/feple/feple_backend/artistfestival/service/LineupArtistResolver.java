package com.feple.feple_backend.artistfestival.service;

import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 일괄 입력에 적힌 이름으로 한 페스티벌에 출연할 아티스트를 찾는다. 이름·영문명·별명으로 찾고, 이름이 같은
 * 아티스트가 여럿이면 그 페스티벌 라인업에 있는 한 명으로 정한다.
 *
 * @param artists 별명까지 읽어 둔 모든 아티스트
 * @param lineupArtistIds 그 페스티벌 라인업에 있는 아티스트
 */
public record LineupArtistResolver(List<Artist> artists, Set<Long> lineupArtistIds) {

    /** 등록되지 않은 이름이면 비어 있다. 이름이 같은 아티스트 중 누구인지 정할 수 없으면 거부한다. */
    public Optional<Artist> resolve(String text) {
        List<Artist> matched = ArtistNameMatcher.findExact(text, artists);
        if (matched.isEmpty()) return Optional.empty();
        return Optional.of(matched.size() == 1 && !hasNamesake(matched.get(0)) ? matched.get(0)
                : findInLineup(text, matched));
    }

    // 영문명·별명으로 한 명을 찾았더라도 이름이 같은 다른 아티스트가 있을 수 있다. 타임테이블은 이름으로
    // 라인업과 연결되므로, 이럴 때는 그 이름으로 라인업에 있는 아티스트가 한 명이고 바로 그 사람이어야 한다.
    private Artist findInLineup(String text, List<Artist> matched) {
        List<Artist> inLineup = matched.stream()
                .flatMap(this::namesakes).distinct()
                .filter(artist -> lineupArtistIds.contains(artist.getId())).toList();
        if (inLineup.size() != 1 || !matched.contains(inLineup.get(0))) {
            throw new InvalidRequestException(
                    "이름이 같은 아티스트가 여러 명입니다. 출연하는 한 명만 라인업에 먼저 추가해주세요: " + text);
        }
        return inLineup.get(0);
    }

    private boolean hasNamesake(Artist artist) {
        return namesakes(artist).count() > 1;
    }

    // 자기 자신을 포함해 이름이 같은 아티스트
    private Stream<Artist> namesakes(Artist artist) {
        String name = ArtistNameMatcher.normalize(artist.getName());
        return artists.stream().filter(other -> ArtistNameMatcher.normalize(other.getName()).equals(name));
    }
}
