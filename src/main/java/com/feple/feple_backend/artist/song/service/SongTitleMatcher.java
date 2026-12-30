package com.feple.feple_backend.artist.song.service;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.song.entity.Song;
import java.text.Normalizer;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 사람이 적은 곡명으로 한 아티스트의 등록된 곡을 찾는다. 등록된 제목에는 YouTube의 꾸밈말이 붙어 있을 수 있다. */
final class SongTitleMatcher {

    // Live·Inst·Remix는 다른 곡으로 구분해야 하므로 꾸밈말에 넣지 않는다
    private static final String DECORATION =
            "(?:official\\s*)?(?:music\\s*video|m/?v|audio|lyrics?(?:\\s*video)?)|official(?:\\s*video)?|가사";
    private static final Pattern BRACKETED_DECORATION =
            Pattern.compile("[(\\[]\\s*(?:" + DECORATION + "|(?:feat|ft)\\.?\\s[^)\\]]*)\\s*[)\\]]");
    private static final Pattern TRAILING_DECORATION = Pattern.compile("\\s+(?:" + DECORATION + ")\\s*$");
    private static final Pattern BRACKETED = Pattern.compile("[(\\[]([^)\\]]*)[)\\]]");
    // 괄호 안에 이런 말이 있으면 다른 제목이 아니라 다른 버전이다
    private static final Pattern VERSION = Pattern.compile(
            "\\b(?:live|inst(?:rumental)?|remix|acoustic|ver|version|edit|remaster(?:ed)?|sped\\s*up|slowed|mix)\\b"
                    + "|라이브|버전|리믹스|어쿠스틱");

    private SongTitleMatcher() {}

    /**
     * 제목이 같은 곡. 완전히 같은 제목이 없으면 "아이유 - ", "[MV]" 같은 꾸밈말을 뺀 제목으로, 그래도 없으면
     * 괄호 밖·안의 제목으로 비교한다 — "Love wins all (러브 윈즈 올)"은 "러브 윈즈 올"로도 찾는다.
     */
    static List<Song> find(String title, Collection<Song> songs) {
        String wanted = normalize(title);
        if (wanted.isEmpty()) return List.of();
        List<Song> exact = filter(songs, song -> normalize(song.getTitle()).equals(wanted));
        if (!exact.isEmpty()) return exact;
        List<Song> undecorated =
                filter(songs, song -> normalizeUndecorated(song.getTitle(), song.getArtist()).equals(wanted));
        if (!undecorated.isEmpty()) return undecorated;
        Set<String> wantedTitles = alternativeTitles(lowerCase(title));
        return filter(songs, song -> alternativeTitles(undecorated(song.getTitle(), song.getArtist())).stream()
                .anyMatch(wantedTitles::contains));
    }

    /** 제목의 일부만 같은 곡. "Love"와 "Love Dive"처럼 다른 곡일 수 있어 사람에게 확인받을 후보로만 쓴다. */
    static List<Song> findSimilar(String title, Collection<Song> songs) {
        String wanted = normalize(title);
        if (wanted.isEmpty()) return List.of();
        return filter(songs, song -> {
            String registered = normalize(song.getTitle());
            return !registered.isEmpty() && (registered.contains(wanted) || wanted.contains(registered));
        });
    }

    static boolean isSameTitle(String a, String b) {
        String normalized = normalize(a);
        return !normalized.isEmpty() && normalized.equals(normalize(b));
    }

    private static List<Song> filter(Collection<Song> songs, Predicate<Song> condition) {
        return songs.stream().filter(condition).toList();
    }

    private static String normalizeUndecorated(String title, Artist artist) {
        return normalize(undecorated(title, artist));
    }

    // 꾸밈말과 앞에 붙은 아티스트 이름을 뺀 제목(소문자)
    private static String undecorated(String title, Artist artist) {
        String text = BRACKETED_DECORATION.matcher(lowerCase(title)).replaceAll(" ");
        text = TRAILING_DECORATION.matcher(text).replaceAll("");
        return artistPrefix(artist).matcher(text).replaceFirst("");
    }

    /**
     * 괄호 밖의 제목과 괄호 안의 제목들. 다른 언어 제목을 괄호로 함께 적는 일이 많아 어느 쪽으로도 찾게 한다.
     * 괄호에 Live·Inst 같은 버전 표시가 있으면 다른 곡이므로 비워 둔다(원곡 제목으로 찾히면 안 된다).
     */
    private static Set<String> alternativeTitles(String text) {
        Set<String> titles = new HashSet<>();
        Matcher bracketed = BRACKETED.matcher(text);
        while (bracketed.find()) {
            if (VERSION.matcher(bracketed.group(1)).find()) return Set.of();
            titles.add(normalize(bracketed.group(1)));
        }
        titles.add(normalize(BRACKETED.matcher(text).replaceAll(" ")));
        titles.remove("");
        return titles;
    }

    // "아이유 - ", "IU(아이유) _ " 처럼 제목 앞에 붙은 아티스트 이름
    private static Pattern artistPrefix(Artist artist) {
        String name = Stream.of(artist.getName(), artist.getNameEn())
                .filter(Objects::nonNull).filter(value -> !value.isBlank())
                .map(value -> Pattern.quote(lowerCase(value.strip())))
                .collect(Collectors.joining("|", "(?:", ")"));
        return Pattern.compile("^\\s*" + name + "\\s*(?:\\(" + name + "\\))?\\s*[-–—_:|]");
    }

    private static String normalize(String title) {
        return lowerCase(title).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String lowerCase(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
}
