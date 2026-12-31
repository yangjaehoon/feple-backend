package com.feple.feple_backend.artist.song.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class YoutubeVideoIdTest {

    // 앱(url_validator.dart isValidYoutubeUrl)이 받는 주소는 서버도 받아야 한다
    @ParameterizedTest
    @ValueSource(strings = {
        "https://www.youtube.com/watch?v=abcdefghijk",
        "http://youtube.com/watch?v=abcdefghijk",
        "HTTPS://M.YouTube.com/watch?v=abcdefghijk",
        "https://music.youtube.com/watch?v=abcdefghijk&list=x",
        "https://youtu.be/abcdefghijk",
        "https://www.youtube-nocookie.com/embed/abcdefghijk",
        "https://youtube.com:443/watch?v=abcdefghijk",
        "  https://youtu.be/abcdefghijk  ",
        "https://www.youtube.com/results?search_query=밤 편지"
    })
    void 유튜브_주소는_받는다(String url) {
        assertThat(YoutubeVideoId.isYoutubeUrl(url)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "javascript:alert(1)",
        "javascript://youtube.com/%0Aalert(1)",
        "data:text/html,<script>alert(1)</script>",
        "https://youtube.com.evil.com/watch?v=abcdefghijk",
        "https://evil.com/?q=youtube.com",
        "https://youtube.com@evil.com/watch",
        "ftp://youtube.com/watch?v=abcdefghijk",
        "youtube.com/watch?v=abcdefghijk",
        "abcdefghijk"
    })
    void 유튜브가_아닌_주소는_거부한다(String url) {
        assertThat(YoutubeVideoId.isYoutubeUrl(url)).isFalse();
    }
}
