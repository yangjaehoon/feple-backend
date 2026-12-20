package com.feple.feple_backend.artist.song.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.song.entity.Song;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SongTitleMatcherTest {

    private static final Artist IU = Artist.builder().name("아이유").nameEn("IU").build();

    private static List<Song> songs(String... titles) {
        return Stream.of(titles)
                .map(title -> Song.builder().title(title).youtubeVideoId(title).artist(IU).build()).toList();
    }

    private static List<String> find(String title, String... registered) {
        return SongTitleMatcher.find(title, songs(registered)).stream().map(Song::getTitle).toList();
    }

    @Test
    void 띄어쓰기와_대소문자와_기호는_무시한다() {
        assertThat(find("love wins-all", "Love Wins All", "Love")).containsExactly("Love Wins All");
    }

    @Test
    void 제목에_붙은_꾸밈말과_아티스트_이름은_무시한다() {
        assertThat(find("좋은 날", "아이유 - 좋은 날 MV")).hasSize(1);
        assertThat(find("좋은 날", "[MV] IU(아이유) _ 좋은 날")).hasSize(1);
        assertThat(find("팔레트", "팔레트 (Feat. G-DRAGON) [Official Music Video]")).hasSize(1);
    }

    @Test
    void 다른_버전이나_일부만_같은_곡은_같은_곡으로_보지_않는다() {
        assertThat(find("Love", "Love Dive")).isEmpty();
        assertThat(find("밤편지", "밤편지 (Inst.)", "밤편지 (Live)", "밤편지 라이브")).isEmpty();
    }

    @Test
    void 일부만_같은_곡은_후보로만_알려준다() {
        assertThat(SongTitleMatcher.findSimilar("Love", songs("Love Dive", "팔레트")))
                .extracting(Song::getTitle).containsExactly("Love Dive");
        assertThat(SongTitleMatcher.findSimilar("!!", songs("팔레트"))).isEmpty();
    }
}
