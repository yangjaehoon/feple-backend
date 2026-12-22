package com.feple.feple_backend.artist.song.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.dto.YoutubeVideoDto;
import com.feple.feple_backend.artist.song.entity.Song;
import com.feple.feple_backend.artist.song.repository.SongRepository;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.global.bulk.CsvLine;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class SongBulkServiceTest {

    private static final String ID_A = "aaaaaaaaaaa";
    private static final String ID_B = "bbbbbbbbbbb";

    @Mock YoutubeSearchService youtubeSearchService;
    @Mock ArtistRepository artistRepository;
    @Mock SongRepository songRepository;

    private SongBulkService service;

    @BeforeEach
    void setUp() {
        service = new SongBulkService(youtubeSearchService, new SongBulkWriter(artistRepository, songRepository),
                TransactionOperations.withoutTransaction());
    }

    private void givenRegistered(Song... songs) {
        given(artistRepository.findByIdForUpdate(1L))
                .willReturn(Optional.of(Artist.builder().id(1L).name("아이유").build()));
        given(songRepository.findByArtistIdOrderByIdDesc(1L)).willReturn(List.of(songs));
    }

    private static YoutubeVideoDto video(String id, String title) {
        return YoutubeVideoDto.builder().videoId(id).title(title).build();
    }

    private static List<Status> statuses(BulkResult result) {
        return result.rows().stream().map(BulkResult.Row::status).toList();
    }

    @Test
    void URL만_적으면_YouTube_제목으로_곡명을_적으면_그_이름으로_저장한다() {
        givenRegistered();
        given(youtubeSearchService.fetchVideos(List.of(ID_A, ID_B)))
                .willReturn(Map.of(ID_A, video(ID_A, "영상 제목"), ID_B, video(ID_B, "다른 제목")));
        given(songRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));

        BulkResult result = service.registerSongs(1L,
                "https://youtu.be/" + ID_A + "\n밤편지, https://www.youtube.com/watch?v=" + ID_B);

        assertThat(result.rows()).extracting(BulkResult.Row::detail).containsExactly("영상 제목", "밤편지");
        assertThat(statuses(result)).containsOnly(Status.ADDED);
    }

    @Test
    void 등록된_영상이나_같은_제목과_목록_안의_중복은_건너뛴다() {
        givenRegistered(Song.builder().id(9L).title("좋은 날").youtubeVideoId(ID_A).build());
        given(youtubeSearchService.fetchVideos(anyList()))
                .willReturn(Map.of(ID_A, video(ID_A, "[MV] 좋은 날"), ID_B, video(ID_B, "팔레트"),
                        "ccccccccccc", video("ccccccccccc", "좋은날")));
        given(songRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));

        BulkResult result = service.registerSongs(1L, String.join("\n", ID_A, "ccccccccccc", ID_B, ID_B));

        assertThat(statuses(result)).containsExactly(Status.SKIPPED, Status.SKIPPED, Status.ADDED, Status.SKIPPED);
        then(songRepository).should(times(1)).save(any());
    }

    @Test
    void 잘못된_줄이_있어도_나머지는_저장하고_이유를_알린다() {
        givenRegistered();
        given(youtubeSearchService.fetchVideos(List.of(ID_A, ID_B))).willReturn(Map.of(ID_B, video(ID_B, "팔레트")));
        given(songRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));

        BulkResult result = service.registerSongs(1L, String.join("\n", "링크 아님", ID_A, ID_B));

        assertThat(statuses(result)).containsExactly(Status.FAILED, Status.FAILED, Status.ADDED);
        assertThat(result.rows().get(1).detail()).contains("YouTube에 없는 영상");
    }

    @Test
    void YouTube_조회에_실패하면_아무것도_저장하지_않는다() {
        given(youtubeSearchService.fetchVideos(anyList()))
                .willThrow(new InvalidRequestException("YouTube가 응답하지 않습니다."));

        assertThatThrownBy(() -> service.registerSongs(1L, ID_A)).isInstanceOf(InvalidRequestException.class);
        then(songRepository).should(never()).save(any());
    }

    @Test
    void 줄에서_영상과_곡명을_나눈다() {
        assertThat(parse("https://youtu.be/" + ID_A + "?si=x, 하나, 둘"))
                .extracting(SongBulkService.SongLine::videoId, SongBulkService.SongLine::title)
                .containsExactly(ID_A, "하나, 둘");
        assertThat(parse("\"https://youtu.be/" + ID_A + "\",\"사랑, 그것\""))
                .extracting(SongBulkService.SongLine::videoId, SongBulkService.SongLine::title)
                .containsExactly(ID_A, "사랑, 그것");
        assertThat(parse(ID_A + "\t좋은 날"))
                .extracting(SongBulkService.SongLine::videoId, SongBulkService.SongLine::title)
                .containsExactly(ID_A, "좋은 날");
    }

    @Test
    void 한_줄에_URL이_둘이면_조용히_버리지_않고_거부한다() {
        assertThat(parse("https://youtu.be/" + ID_A + " https://youtu.be/" + ID_B).problem())
                .contains("URL을 하나만");
    }

    private static SongBulkService.SongLine parse(String line) {
        return SongBulkService.SongLine.parse(CsvLine.parse(line, 1).get(0));
    }

    @Test
    void 미리보기도_같은_결과를_돌려준다() {
        givenRegistered();
        given(youtubeSearchService.fetchVideos(List.of(ID_A))).willReturn(Map.of(ID_A, video(ID_A, "영상 제목")));
        given(songRepository.save(any())).willAnswer(invocation -> invocation.getArgument(0));

        BulkResult result = service.previewSongs(1L, "https://youtu.be/" + ID_A);

        assertThat(statuses(result)).containsExactly(Status.ADDED);
    }
}
