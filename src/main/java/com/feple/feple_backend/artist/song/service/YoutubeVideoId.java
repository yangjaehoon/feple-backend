package com.feple.feple_backend.artist.song.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/** YouTube URL(watch, youtu.be, shorts 등)이나 영상 ID 문자열에서 영상 ID를 뽑는다. */
public final class YoutubeVideoId {

    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_\\-]{11}");
    private static final String VIDEO_PARAM = "v=";

    private YoutubeVideoId() {}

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
