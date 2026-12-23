package com.feple.feple_backend.artist.song.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.dto.FestivalSetlistEntryDto;
import com.feple.feple_backend.artist.song.dto.SaveSongDto;
import com.feple.feple_backend.artist.song.dto.SongFestivalDto;
import com.feple.feple_backend.artist.song.dto.SongResponseDto;
import com.feple.feple_backend.artist.song.dto.UpdateSongDto;
import com.feple.feple_backend.artist.song.dto.YoutubeVideoDto;
import com.feple.feple_backend.artist.song.entity.ArtistFestivalSong;
import com.feple.feple_backend.artist.song.entity.Song;
import com.feple.feple_backend.artist.song.repository.ArtistFestivalSongRepository;
import com.feple.feple_backend.artist.song.repository.SongRepository;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class SongServiceImplTest {

    @Mock SongRepository songRepository;
    @Mock ArtistRepository artistRepository;
    @Mock ArtistFestivalRepository artistFestivalRepository;
    @Mock ArtistFestivalSongRepository artistFestivalSongRepository;
    @Mock YoutubeSearchService youtubeSearchService;
    @Mock FileStorageService fileStorageService;
    @Mock TransactionOperations transactionOperations;

    @InjectMocks SongServiceImpl service;

    private Artist artist(Long id) {
        return Artist.builder().id(id).name("아티스트" + id).build();
    }

    private Song song(Long id, String title, Artist artist) {
        return Song.builder().id(id).title(title).youtubeVideoId("yt" + id).artist(artist).build();
    }

    // ── getSongsByArtistId ────────────────────────────────────────────────

    @Test
    void 아티스트_곡_목록_없으면_빈리스트() {
        given(songRepository.findByArtistIdOrderByIdDesc(1L)).willReturn(List.of());

        assertThat(service.getSongsByArtistId(1L)).isEmpty();
        then(artistFestivalSongRepository).shouldHaveNoInteractions();
    }

    @Test
    void 아티스트_곡_목록_페스티벌횟수_내림차순_정렬() {
        Artist artist = artist(1L);
        Song songA = song(1L, "B곡", artist);
        Song songB = song(2L, "A곡", artist);
        given(songRepository.findByArtistIdOrderByIdDesc(1L)).willReturn(List.of(songA, songB));
        given(artistFestivalSongRepository.countGroupedBySongForArtist(1L))
                .willReturn(List.<Object[]>of(new Object[]{1L, 1L}, new Object[]{2L, 3L}));

        List<SongResponseDto> result = service.getSongsByArtistId(1L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getTitle()).isEqualTo("A곡");
        assertThat(result.get(0).getFestivalCount()).isEqualTo(3);
        assertThat(result.get(1).getTitle()).isEqualTo("B곡");
    }

    // ── getSongFestivals ──────────────────────────────────────────────────

    @Test
    void 곡의_페스티벌_목록_조회() {
        ArtistFestivalSong afs = mock(ArtistFestivalSong.class);
        given(afs.getFestivalId()).willReturn(10L);
        given(afs.getFestivalTitle()).willReturn("펜타포트");
        given(afs.getFestivalStartDate()).willReturn(java.time.LocalDate.of(2026, 8, 1));
        given(artistFestivalSongRepository.findBySongIdWithFestival(1L)).willReturn(List.of(afs));

        List<SongFestivalDto> result = service.getSongFestivals(1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getFestivalTitle()).isEqualTo("펜타포트");
        assertThat(result.get(0).getStartDate()).isEqualTo("2026-08-01");
    }

    // ── searchYoutube / previewVideo ──────────────────────────────────────

    @Test
    void 유튜브_검색은_YoutubeSearchService에_위임() {
        service.searchYoutube("아이유", "좋은날");

        then(youtubeSearchService).should().search("아이유", "좋은날");
    }

    @Test
    void 미리보기는_URL의_영상을_반환() {
        YoutubeVideoDto video = YoutubeVideoDto.builder().videoId("dQw4w9WgXcQ").title("곡").build();
        given(youtubeSearchService.fetchVideos(List.of("dQw4w9WgXcQ"))).willReturn(Map.of("dQw4w9WgXcQ", video));

        assertThat(service.previewVideo("https://youtu.be/dQw4w9WgXcQ")).isEqualTo(video);
    }

    @Test
    void 미리보기_URL이_아니면_이유를_알린다() {
        assertThatThrownBy(() -> service.previewVideo("유튜브 아님"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("YouTube URL이나 영상 ID가 아닙니다");
        then(youtubeSearchService).shouldHaveNoInteractions();
    }

    @Test
    void 미리보기_없는_영상이면_이유를_알린다() {
        given(youtubeSearchService.fetchVideos(List.of("dQw4w9WgXcQ"))).willReturn(Map.of());

        assertThatThrownBy(() -> service.previewVideo("dQw4w9WgXcQ"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("YouTube에 없는 영상입니다");
    }

    // ── saveSong ──────────────────────────────────────────────────────────

    @Test
    void 곡_저장_성공() {
        Artist artist = artist(1L);
        given(artistRepository.findByIdForUpdate(1L)).willReturn(Optional.of(artist));
        given(songRepository.existsByYoutubeVideoIdAndArtistId("yt1", 1L)).willReturn(false);
        given(songRepository.save(any())).willReturn(song(100L, "제목", artist));

        SaveSongDto dto = new SaveSongDto();
        dto.setYoutubeVideoId("yt1");
        dto.setTitle("제목");

        SongResponseDto result = service.saveSong(1L, dto);

        assertThat(result.getId()).isEqualTo(100L);
    }

    @Test
    void 곡_저장_이미_등록된_곡이면_예외() {
        given(artistRepository.findByIdForUpdate(1L)).willReturn(Optional.of(artist(1L)));
        given(songRepository.existsByYoutubeVideoIdAndArtistId("yt1", 1L)).willReturn(true);

        SaveSongDto dto = new SaveSongDto();
        dto.setYoutubeVideoId("yt1");
        dto.setTitle("제목");

        assertThatThrownBy(() -> service.saveSong(1L, dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("이미 등록된 곡입니다.");
    }

    @Test
    void 곡_저장_아티스트_없으면_예외() {
        given(artistRepository.findByIdForUpdate(1L)).willReturn(Optional.empty());

        SaveSongDto dto = new SaveSongDto();
        dto.setYoutubeVideoId("yt1");
        dto.setTitle("제목");

        assertThatThrownBy(() -> service.saveSong(1L, dto))
                .isInstanceOf(NoSuchElementException.class);
    }

    // ── saveSongIfAbsent ─────────────────────────────────────────────────

    @Test
    void 곡_저장_중복없으면_값_반환() {
        Artist artist = artist(1L);
        given(artistRepository.findByIdForUpdate(1L)).willReturn(Optional.of(artist));
        given(songRepository.existsByYoutubeVideoIdAndArtistId("yt1", 1L)).willReturn(false);
        given(songRepository.save(any())).willReturn(song(100L, "제목", artist));

        SaveSongDto dto = new SaveSongDto();
        dto.setYoutubeVideoId("yt1");
        dto.setTitle("제목");

        Optional<SongResponseDto> result = service.saveSongIfAbsent(1L, dto);

        assertThat(result).isPresent();
        assertThat(result.get().getId()).isEqualTo(100L);
    }

    @Test
    void 곡_저장_이미_등록된_곡이면_예외없이_빈값_반환() {
        given(artistRepository.findByIdForUpdate(1L)).willReturn(Optional.of(artist(1L)));
        given(songRepository.existsByYoutubeVideoIdAndArtistId("yt1", 1L)).willReturn(true);

        SaveSongDto dto = new SaveSongDto();
        dto.setYoutubeVideoId("yt1");
        dto.setTitle("제목");

        Optional<SongResponseDto> result = service.saveSongIfAbsent(1L, dto);

        assertThat(result).isEmpty();
    }

    // ── deleteSong ────────────────────────────────────────────────────────

    @Test
    void 곡_삭제_성공() {
        Song song = song(1L, "제목", artist(10L));
        given(songRepository.findById(1L)).willReturn(Optional.of(song));

        service.deleteSong(10L, 1L);

        then(songRepository).should().delete(song);
    }

    @Test
    void 곡_삭제_다른_아티스트_곡이면_예외() {
        Song song = song(1L, "제목", artist(10L));
        given(songRepository.findById(1L)).willReturn(Optional.of(song));

        assertThatThrownBy(() -> service.deleteSong(999L, 1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("해당 아티스트의 곡이 아닙니다.");
        then(songRepository).should(never()).delete(any());
    }

    // ── updateSong ────────────────────────────────────────────────────────

    private static UpdateSongDto updateSongDto(String title, String videoUrl) {
        UpdateSongDto dto = new UpdateSongDto();
        dto.setTitle(title);
        dto.setVideoUrl(videoUrl);
        return dto;
    }

    private Song songWithVideo(String videoId) {
        return Song.builder().id(1L).title("옛 제목").youtubeVideoId(videoId).thumbnailUrl("old.jpg").artist(artist(10L)).build();
    }

    // 반영 단계: 트랜잭션 콜백을 그대로 실행하고, 곡 등록과 같은 아티스트 행 잠금을 잡는다
    private void givenUpdateTransaction() {
        willAnswer(invocation -> {
            invocation.<Consumer<TransactionStatus>>getArgument(0).accept(null);
            return null;
        }).given(transactionOperations).executeWithoutResult(any());
        given(artistRepository.findByIdForUpdate(10L)).willReturn(Optional.of(artist(10L)));
    }

    @Test
    void 곡_수정_영상주소가_없으면_제목만_바꾸고_YouTube를_부르지_않는다() {
        givenUpdateTransaction();
        Song song = songWithVideo("abcdefghijk");
        given(songRepository.findById(1L)).willReturn(Optional.of(song));

        service.updateSong(10L, 1L, updateSongDto(" 새 제목 ", " "));

        assertThat(song.getTitle()).isEqualTo("새 제목");
        assertThat(song.getYoutubeVideoId()).isEqualTo("abcdefghijk");
        then(songRepository).should().save(song);
        then(youtubeSearchService).shouldHaveNoInteractions();
    }

    @Test
    void 곡_수정_지금과_같은_영상이면_YouTube를_다시_부르지_않는다() {
        givenUpdateTransaction();
        Song song = songWithVideo("abcdefghijk");
        given(songRepository.findById(1L)).willReturn(Optional.of(song));

        service.updateSong(10L, 1L, updateSongDto("새 제목", "https://youtu.be/abcdefghijk"));

        assertThat(song.getThumbnailUrl()).isEqualTo("old.jpg");
        then(youtubeSearchService).shouldHaveNoInteractions();
    }

    @Test
    void 곡_수정_다른_영상이면_영상과_썸네일을_바꾼다() {
        givenUpdateTransaction();
        Song song = songWithVideo("abcdefghijk");
        given(songRepository.findById(1L)).willReturn(Optional.of(song));
        given(youtubeSearchService.fetchVideos(List.of("zyxwvutsrqp"))).willReturn(Map.of("zyxwvutsrqp",
                YoutubeVideoDto.builder().videoId("zyxwvutsrqp").title("영상").thumbnailUrl("new.jpg").build()));

        service.updateSong(10L, 1L, updateSongDto("새 제목", "https://youtu.be/zyxwvutsrqp"));

        assertThat(song.getYoutubeVideoId()).isEqualTo("zyxwvutsrqp");
        assertThat(song.getThumbnailUrl()).isEqualTo("new.jpg");
        assertThat(song.getTitle()).isEqualTo("새 제목");
    }

    @Test
    void 곡_수정_이미_등록된_영상으로_바꾸면_예외이고_아무것도_바꾸지_않는다() {
        givenUpdateTransaction();
        Song song = songWithVideo("abcdefghijk");
        given(songRepository.findById(1L)).willReturn(Optional.of(song));
        given(youtubeSearchService.fetchVideos(List.of("zyxwvutsrqp"))).willReturn(Map.of("zyxwvutsrqp",
                YoutubeVideoDto.builder().videoId("zyxwvutsrqp").title("영상").build()));
        given(songRepository.existsByYoutubeVideoIdAndArtistId("zyxwvutsrqp", 10L)).willReturn(true);

        assertThatThrownBy(() -> service.updateSong(10L, 1L, updateSongDto("새 제목", "zyxwvutsrqp")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("이 아티스트에 이미 등록된 영상입니다.");
        assertThat(song.getTitle()).isEqualTo("옛 제목");
        then(songRepository).should(never()).save(any());
    }

    @Test
    void 곡_수정_반영_중_유니크_제약에_걸리면_중복_안내로_바꾼다() {
        given(songRepository.findById(1L)).willReturn(Optional.of(songWithVideo("abcdefghijk")));
        willThrow(new DataIntegrityViolationException("uk")).given(transactionOperations).executeWithoutResult(any());

        assertThatThrownBy(() -> service.updateSong(10L, 1L, updateSongDto("새 제목", null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("이 아티스트에 이미 등록된 영상입니다.");
    }

    @Test
    void 곡_수정_다른_아티스트_곡이면_예외() {
        given(songRepository.findById(1L)).willReturn(Optional.of(songWithVideo("abcdefghijk")));

        assertThatThrownBy(() -> service.updateSong(999L, 1L, updateSongDto("새 제목", null)))
                .isInstanceOf(InvalidRequestException.class);
        then(songRepository).should(never()).save(any());
    }

    // ── getFestivalSetlist ────────────────────────────────────────────────

    @Test
    void 페스티벌_셋리스트_참여아티스트_없으면_빈리스트() {
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(1L)).willReturn(List.of());

        assertThat(service.getFestivalSetlist(1L)).isEmpty();
        then(artistFestivalSongRepository).shouldHaveNoInteractions();
    }

    @Test
    void 페스티벌_셋리스트_아티스트별로_곡_그룹핑() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getId()).willReturn(5L);
        given(af.getArtistId()).willReturn(1L);
        given(af.getArtistName()).willReturn("아이유");
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(1L)).willReturn(List.of(af));

        ArtistFestivalSong afs = mock(ArtistFestivalSong.class);
        given(afs.getArtistFestivalId()).willReturn(5L);
        given(afs.getSong()).willReturn(song(1L, "좋은날", artist(1L)));
        given(artistFestivalSongRepository.findByFestivalIdWithDetails(1L)).willReturn(List.of(afs));

        List<FestivalSetlistEntryDto> result = service.getFestivalSetlist(1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getArtistName()).isEqualTo("아이유");
        assertThat(result.get(0).getSongs()).hasSize(1);
        assertThat(result.get(0).getSongs().get(0).getTitle()).isEqualTo("좋은날");
    }

    @Test
    void 페스티벌_셋리스트_미등록이면_아티스트_평소곡으로_대체() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getId()).willReturn(5L);
        given(af.getArtistId()).willReturn(1L);
        given(af.getArtistName()).willReturn("아이유");
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(1L)).willReturn(List.of(af));
        given(artistFestivalSongRepository.findByFestivalIdWithDetails(1L)).willReturn(List.of());

        Artist artist = artist(1L);
        given(songRepository.findByArtistIdInOrderByIdDesc(List.of(1L)))
                .willReturn(List.of(song(10L, "평소곡", artist)));
        given(artistFestivalSongRepository.countGroupedBySongForArtists(List.of(1L))).willReturn(List.of());

        List<FestivalSetlistEntryDto> result = service.getFestivalSetlist(1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getSongs()).extracting(SongResponseDto::getTitle).containsExactly("평소곡");
    }

    @Test
    void 페스티벌_셋리스트_미등록_아티스트가_여러명이면_배치로_한번에_조회() {
        ArtistFestival af1 = mock(ArtistFestival.class);
        given(af1.getId()).willReturn(5L);
        given(af1.getArtistId()).willReturn(1L);
        ArtistFestival af2 = mock(ArtistFestival.class);
        given(af2.getId()).willReturn(6L);
        given(af2.getArtistId()).willReturn(2L);
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(1L)).willReturn(List.of(af1, af2));
        given(artistFestivalSongRepository.findByFestivalIdWithDetails(1L)).willReturn(List.of());

        given(songRepository.findByArtistIdInOrderByIdDesc(List.of(1L, 2L))).willReturn(List.of(
                song(10L, "아티스트1곡", artist(1L)),
                song(20L, "아티스트2곡", artist(2L))));
        given(artistFestivalSongRepository.countGroupedBySongForArtists(List.of(1L, 2L))).willReturn(List.of());

        List<FestivalSetlistEntryDto> result = service.getFestivalSetlist(1L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getSongs()).extracting(SongResponseDto::getTitle).containsExactly("아티스트1곡");
        assertThat(result.get(1).getSongs()).extracting(SongResponseDto::getTitle).containsExactly("아티스트2곡");
        // 아티스트별 배치 쿼리가 한 번씩만 호출됐는지 확인 — N+1 회귀 방지
        then(songRepository).should().findByArtistIdInOrderByIdDesc(List.of(1L, 2L));
        then(songRepository).should(never()).findByArtistIdOrderByIdDesc(any());
    }

    @Test
    void 페스티벌_셋리스트_미등록이고_아티스트_곡도_없으면_빈리스트() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getId()).willReturn(5L);
        given(af.getArtistId()).willReturn(1L);
        given(artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(1L)).willReturn(List.of(af));
        given(artistFestivalSongRepository.findByFestivalIdWithDetails(1L)).willReturn(List.of());
        given(songRepository.findByArtistIdInOrderByIdDesc(List.of(1L))).willReturn(List.of());

        List<FestivalSetlistEntryDto> result = service.getFestivalSetlist(1L);

        assertThat(result.get(0).getSongs()).isEmpty();
    }

    // ── getSetlistCounts ──────────────────────────────────────────────────

    @Test
    void 셋리스트_카운트_빈리스트면_쿼리없이_빈맵() {
        assertThat(service.getSetlistCounts(List.of())).isEmpty();
        then(artistFestivalSongRepository).shouldHaveNoInteractions();
    }

    @Test
    void 셋리스트_카운트_조회() {
        given(artistFestivalSongRepository.countGroupedByArtistFestivalIds(List.of(1L)))
                .willReturn(List.<Object[]>of(new Object[]{1L, 3L}));

        assertThat(service.getSetlistCounts(List.of(1L))).containsEntry(1L, 3);
    }

    // ── getSetlist ────────────────────────────────────────────────────────

    @Test
    void 셋리스트_조회_위임() {
        List<ArtistFestivalSong> list = List.of(mock(ArtistFestivalSong.class));
        given(artistFestivalSongRepository.findByArtistFestivalId(5L)).willReturn(list);

        assertThat(service.getSetlist(5L)).isEqualTo(list);
    }

    // ── updateSetlist / saveSetlist ───────────────────────────────────────

    @Test
    void 셋리스트_수정_다른_페스티벌이면_예외() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getFestivalId()).willReturn(999L);
        given(artistFestivalRepository.findById(5L)).willReturn(Optional.of(af));

        assertThatThrownBy(() -> service.updateSetlist(1L, 5L, Set.of(1L)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("해당 아티스트는 이 페스티벌에 참여하지 않습니다.");
    }

    @Test
    void 셋리스트_수정_성공시_기존_삭제_후_재저장() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getFestivalId()).willReturn(1L);
        given(af.getId()).willReturn(5L);
        given(af.getArtistId()).willReturn(1L);
        given(artistFestivalRepository.findById(5L)).willReturn(Optional.of(af));
        given(songRepository.findAllById(Set.of(1L, 2L))).willReturn(List.of(song(1L, "곡1", artist(1L))));

        service.updateSetlist(1L, 5L, Set.of(1L, 2L));

        then(artistFestivalSongRepository).should().deleteByArtistFestivalId(5L);
        then(artistFestivalSongRepository).should().saveAll(any());
    }

    @Test
    void 셋리스트_저장_songIds_비어있으면_삭제만_수행() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getId()).willReturn(5L);
        given(artistFestivalRepository.findByIdForUpdate(5L)).willReturn(Optional.of(af));

        service.saveSetlist(5L, Set.of());

        then(artistFestivalSongRepository).should().deleteByArtistFestivalId(5L);
        then(songRepository).should(never()).findAllById(any());
    }

    @Test
    void 셋리스트_저장_songIds_null이면_삭제만_수행() {
        ArtistFestival af = mock(ArtistFestival.class);
        given(af.getId()).willReturn(5L);
        given(artistFestivalRepository.findByIdForUpdate(5L)).willReturn(Optional.of(af));

        service.saveSetlist(5L, null);

        then(artistFestivalSongRepository).should().deleteByArtistFestivalId(5L);
        then(artistFestivalSongRepository).should(never()).saveAll(any());
    }
}
