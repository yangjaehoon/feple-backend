package com.feple.feple_backend.artist.song.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** YouTube URL(watch, youtu.be, shorts 등)이나 영상 ID 문자열에서 영상 ID를 뽑는다. */
public final class YoutubeVideoId {

    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_\\-]{11}");
    private static final String VIDEO_PARAM = "v=";

    /** 사용자가 적을 수 있는 유튜브 주소의 호스트 — 앱(url_validator.dart의 _youtubeHosts)과 같은 목록. */
    private static final Set<String> YOUTUBE_HOSTS = Set.of(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
            "youtube-nocookie.com", "www.youtube-nocookie.com", "youtu.be");
    private static final Set<String> WEB_SCHEMES = Set.of("http", "https");
    private static final String SCHEME_SEPARATOR = "://";

    private YoutubeVideoId() {}

    /**
     * http(s)로 시작하는 유튜브 도메인 주소인지. 곡 요청의 유튜브 주소는 관리자 화면에 링크로 그려지므로,
     * {@code javascript:}·{@code data:} 같은 주소나 다른 사이트 주소(피싱)를 받지 않기 위해 쓴다.
     *
     * <p>java.net.URI는 경로·쿼리의 공백 등을 거부해 앱(Dart Uri.tryParse)이 통과시킨 주소를 서버가
     * 거절하게 되므로, 판단에 필요한 스킴과 호스트만 직접 잘라 본다.
     */
    public static boolean isYoutubeUrl(String url) {
        if (url == null) return false;
        String trimmed = url.trim();
        int separator = trimmed.indexOf(SCHEME_SEPARATOR);
        if (separator <= 0) return false;
        String scheme = trimmed.substring(0, separator).toLowerCase(Locale.ROOT);
        return WEB_SCHEMES.contains(scheme)
                && YOUTUBE_HOSTS.contains(hostOf(trimmed.substring(separator + SCHEME_SEPARATOR.length())));
    }

    // "user@host:port/path?query#fragment"에서 host만 꺼낸다 (사용자 정보·포트 제외)
    private static String hostOf(String afterScheme) {
        int authorityEnd = afterScheme.length();
        for (char delimiter : new char[] {'/', '?', '#'}) {
            int index = afterScheme.indexOf(delimiter);
            if (index >= 0) authorityEnd = Math.min(authorityEnd, index);
        }
        String authority = afterScheme.substring(0, authorityEnd);
        String hostAndPort = authority.substring(authority.lastIndexOf('@') + 1);
        int portStart = hostAndPort.indexOf(':');
        String host = portStart >= 0 ? hostAndPort.substring(0, portStart) : hostAndPort;
        return host.toLowerCase(Locale.ROOT);
    }

    public static Optional<String> extract(String urlOrId) {
        if (urlOrId == null || urlOrId.isBlank()) return Optional.empty();
        String trimmed = urlOrId.trim();
        if (isId(trimmed)) return Optional.of(trimmed);
        try {
            URI uri = new URI(trimmed);
            return fromQuery(uri).or(() -> fromPath(uri));
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    private static boolean isId(String text) {
        return ID.matcher(text).matches();
    }

    // youtube.com/watch?v=ID, music.youtube.com/watch?v=ID
    private static Optional<String> fromQuery(URI uri) {
        if (uri.getQuery() == null) return Optional.empty();
        return Arrays.stream(uri.getQuery().split("&"))
                .filter(param -> param.startsWith(VIDEO_PARAM))
                .map(param -> param.substring(VIDEO_PARAM.length()))
                .filter(YoutubeVideoId::isId)
                .findFirst();
    }

    // youtu.be/ID 형태 — 가장 뒤쪽 경로부터 본다
    private static Optional<String> fromPath(URI uri) {
        if (uri.getPath() == null) return Optional.empty();
        return Arrays.stream(uri.getPath().split("/"))
                .filter(YoutubeVideoId::isId)
                .reduce((first, second) -> second);
    }
}
