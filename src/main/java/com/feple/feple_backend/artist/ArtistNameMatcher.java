package com.feple.feple_backend.artist;

import com.feple.feple_backend.artist.entity.Artist;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** 띄어쓰기·대소문자 차이를 무시하고 아티스트를 이름(한글/영문)과 별명으로 찾는다. */
public final class ArtistNameMatcher {

    private ArtistNameMatcher() {}

    /** 이름이 일치하는 아티스트가 있으면 별명은 보지 않는다. 결과가 여러 명이면 동명이인이다. */
    public static List<Artist> findExact(String name, Collection<Artist> artists) {
        String normalized = normalize(name);
        if (normalized.isEmpty()) return List.of();
        List<Artist> byName = artists.stream().filter(artist -> matchesName(artist, normalized)).toList();
        if (!byName.isEmpty()) return byName;
        return artists.stream().filter(artist -> matchesAlias(artist, normalized)).toList();
    }

    /** 이름·영문명·별명 중 하나라도 names(정규화된 이름들)와 겹치는지 */
    public static boolean hasAnyName(Artist artist, Collection<String> names) {
        return names.stream().anyMatch(name -> matchesName(artist, name) || matchesAlias(artist, name));
    }

    public static boolean matchesName(Artist artist, String normalizedName) {
        return equalsNormalized(artist.getName(), normalizedName)
                || equalsNormalized(artist.getNameEn(), normalizedName);
    }

    public static boolean matchesAlias(Artist artist, String normalizedName) {
        return artist.getAliases().stream().anyMatch(alias -> equalsNormalized(alias, normalizedName));
    }

    /** "다이나믹 듀오"와 "다이나믹듀오"처럼 띄어쓰기만 다른 이름을 같게 본다. */
    public static String normalize(String text) {
        return text == null ? "" : text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static boolean equalsNormalized(String candidate, String normalizedName) {
        return candidate != null && normalize(candidate).equals(normalizedName);
    }
}
