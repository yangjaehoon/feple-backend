package com.feple.feple_backend.artist.song.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.entity.ArtistFestivalSong;
import com.feple.feple_backend.artist.song.entity.Song;
import com.feple.feple_backend.artist.song.repository.ArtistFestivalSongRepository;
import com.feple.feple_backend.artist.song.repository.SongRepository;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SetlistBulkServiceTest {

    @Mock ArtistRepository artistRepository;
    @Mock ArtistFestivalRepository artistFestivalRepository;
    @Mock ArtistFestivalSongRepository artistFestivalSongRepository;
    @Mock SongRepository songRepository;
    @Mock AdminReviewService adminReviewService;

    @InjectMocks SetlistBulkService service;

    private final Artist iu = Artist.builder().id(1L).name("아이유").nameEn("IU").aliases(List.of("이지은")).build();

    private static Song song(Long id, String title, Artist artist) {
        return Song.builder().id(id).title(title).youtubeVideoId("yt" + id).artist(artist).build();
    }

    private void givenLineup(List<Song> songs, List<ArtistFestivalSong> setlist) {
        ArtistFestival appearance = mock(ArtistFestival.class);
        given(appearance.getArtist()).willReturn(iu);
        lenient().when(appearance.getId()).thenReturn(5L);
        lenient().when(appearance.getArtistId()).thenReturn(1L);
        lenient().when(appearance.getArtistName()).thenReturn("아이유");
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(7L)).willReturn(List.of(appearance));
        given(songRepository.findByArtistIdInOrderByIdDesc(List.of(1L))).willReturn(songs);
        given(artistFestivalSongRepository.findByFestivalIdWithDetails(7L)).willReturn(setlist);
    }

    private static List<Status> statuses(BulkResult result) {
        return result.rows().stream().map(BulkResult.Row::status).toList();
    }

    @Test
    void 이름_영문명_별명으로_찾아_곡을_연결한다() {
        givenLineup(List.of(song(1L, "좋은 날", iu), song(2L, "밤편지", iu), song(3L, "팔레트", iu)), List.of());

        BulkResult result = service.addSongs(7L, "아이유, 좋은날\niu, 밤편지\n이지은, 팔레트", "https://src.example");

        assertThat(statuses(result)).containsOnly(Status.ADDED);
        then(artistFestivalSongRepository).should(times(3)).save(any());
        then(artistFestivalSongRepository).should(never()).deleteByArtistFestivalId(any());
        then(adminReviewService).should(times(1))
                .markNeedsReview(AdminReviewTarget.SETLIST, 5L, "https://src.example");
    }

    @Test
    void 이미_있는_곡과_같은_줄의_중복은_건너뛴다() {
        ArtistFestivalSong registered = mock(ArtistFestivalSong.class);
        given(registered.getArtistFestivalId()).willReturn(5L);
        given(registered.getSongId()).willReturn(1L);
        givenLineup(List.of(song(1L, "좋은 날", iu), song(2L, "밤편지", iu)), List.of(registered));

        BulkResult result = service.addSongs(7L, "아이유, 좋은 날, 밤편지, 밤편지", "https://src.example");

        assertThat(statuses(result)).containsExactly(Status.SKIPPED, Status.ADDED, Status.SKIPPED);
    }

    @Test
    void 찾지_못하거나_여러_곡이면_연결하지_않고_이유를_알린다() {
        givenLineup(List.of(song(1L, "좋은 날 MV", iu), song(2L, "[MV] 좋은 날", iu), song(3L, "Love Dive", iu)), List.of());

        BulkResult result = service.addSongs(7L, "아이유, 좋은 날, 없는 곡, Love\n모르는 가수, 곡\n\t좋은 날", "https://src.example");

        assertThat(result.rows()).extracting(BulkResult.Row::status).containsOnly(Status.FAILED);
        assertThat(result.rows().get(0).detail()).contains("좋은 날 MV / [MV] 좋은 날");
        // 실패한 곡은 "아티스트, 곡명"으로 남아, 입력칸에 다시 채워도 그대로 읽힌다
        assertThat(result.rows().get(1).input()).isEqualTo("아이유, 없는 곡");
        assertThat(result.rows().get(1).detail()).contains("등록된 곡 중에 없습니다");
        assertThat(result.rows().get(2).detail()).contains("비슷한 곡", "Love Dive");
        assertThat(result.rows().get(3).detail()).contains("참여 아티스트가 아닙니다");
        assertThat(result.rows().get(4).detail()).contains("형식으로 입력");
        then(artistFestivalSongRepository).should(never()).save(any());
        then(adminReviewService).shouldHaveNoInteractions();
    }

    @Test
    void 라인업이_비어_있으면_먼저_등록하라고_알린다() {
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(7L)).willReturn(List.of());

        assertThatThrownBy(() -> service.addSongs(7L, "아이유, 좋은 날", "https://src.example"))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("라인업");
    }

    // ── addSongsToAppearance ─────────────────────────────────────────────

    private ArtistFestival givenAppearance(List<Song> songs, Long... registeredSongIds) {
        ArtistFestival appearance = mock(ArtistFestival.class);
        lenient().when(appearance.getArtist()).thenReturn(iu);
        lenient().when(appearance.getId()).thenReturn(5L);
        lenient().when(appearance.getArtistId()).thenReturn(1L);
        lenient().when(appearance.getArtistName()).thenReturn("아이유");
        given(artistFestivalRepository.findByIdForUpdate(5L)).willReturn(Optional.of(appearance));
        given(songRepository.findByArtistIdInOrderByIdDesc(List.of(1L))).willReturn(songs);
        List<ArtistFestivalSong> setlist = new java.util.ArrayList<>();
        for (Long songId : registeredSongIds) {
            ArtistFestivalSong registered = mock(ArtistFestivalSong.class);
            given(registered.getSongId()).willReturn(songId);
            setlist.add(registered);
        }
        given(artistFestivalSongRepository.findByArtistFestivalId(5L)).willReturn(setlist);
        return appearance;
    }

    @Test
    void 붙여_넣은_곡명을_한_셋리스트에_추가하고_검수_필요로_표시한다() {
        givenAppearance(List.of(song(1L, "좋은 날", iu), song(2L, "밤편지", iu), song(3L, "Hello, World", iu)), 1L);

        BulkResult result = service.addSongsToAppearance(5L, "좋은 날\n밤편지, 없는 곡\n\nHello, World", "https://src.example");

        assertThat(statuses(result)).containsExactly(Status.SKIPPED, Status.ADDED, Status.FAILED, Status.ADDED);
        then(artistFestivalSongRepository).should(times(2)).save(any());
        then(adminReviewService).should().markNeedsReview(AdminReviewTarget.SETLIST, 5L, "https://src.example");
    }

    @Test
    void 추가된_곡이_없으면_검수_상태를_바꾸지_않는다() {
        givenAppearance(List.of(song(1L, "좋은 날", iu)), 1L);

        BulkResult result = service.addSongsToAppearance(5L, "좋은날", null);

        assertThat(statuses(result)).containsExactly(Status.SKIPPED);
        then(adminReviewService).shouldHaveNoInteractions();
    }
}
