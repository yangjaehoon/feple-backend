package com.feple.feple_backend.artist.song.service;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.song.entity.Song;
import java.text.Normalizer;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;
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

    private SongTitleMatcher() {}

    /** 제목이 같은 곡. 완전히 같은 제목이 없을 때만 "아이유 - ", "[MV]" 같은 꾸밈말을 뺀 제목으로 비교한다. */
    static List<Song> find(String title, Collection<Song> songs) {
        String wanted = normalize(title);
        if (wanted.isEmpty()) return List.of();
        List<Song> exact = filter(songs, song -> normalize(song.getTitle()).equals(wanted));
        return !exact.isEmpty() ? exact
                : filter(songs, song -> normalizeUndecorated(song.getTitle(), song.getArtist()).equals(wanted));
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
        String text = BRACKETED_DECORATION.matcher(lowerCase(title)).replaceAll(" ");
        text = TRAILING_DECORATION.matcher(text).replaceAll("");
        return normalize(artistPrefix(artist).matcher(text).replaceFirst(""));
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
