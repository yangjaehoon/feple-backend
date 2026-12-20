package com.feple.feple_backend.artist.song.service;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.dto.SaveSongDto;
import com.feple.feple_backend.artist.song.entity.Song;
import com.feple.feple_backend.artist.song.repository.SongRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** SongBulkService가 준비한 곡을 한 트랜잭션으로 저장한다(자기 호출은 @Transactional이 무시돼 분리). */
@Component
@RequiredArgsConstructor
class SongBulkWriter {

    private final ArtistRepository artistRepository;
    private final SongRepository songRepository;

    /** 저장할 곡, 또는 저장 전에 이미 탈락한 줄(rejection). */
    record Candidate(String input, SaveSongDto song, Row rejection) {

        static Candidate rejected(Row rejection) {
            return new Candidate(rejection.input(), null, rejection);
        }
    }

    // 아티스트 행을 먼저 잠근다 — 응답이 늦어 같은 내용이 두 번 제출돼도 순서대로 처리돼,
    // 뒤 요청은 유니크 제약 오류 대신 "이미 등록된 곡"으로 끝난다.
    @Transactional
    public List<Row> saveAll(Long artistId, List<Candidate> candidates) {
        Artist artist = EntityLoader.getOrThrow(artistRepository::findByIdForUpdate, artistId, "아티스트");
        List<Song> registered = new ArrayList<>(songRepository.findByArtistIdOrderByIdDesc(artistId));
        List<Row> rows = new ArrayList<>();
        for (Candidate candidate : candidates) {
            rows.add(candidate.rejection() != null ? candidate.rejection() : save(artist, candidate, registered));
        }
        return rows;
    }

    private Row save(Artist artist, Candidate candidate, List<Song> registered) {
        SaveSongDto dto = candidate.song();
        Optional<Song> duplicate = registered.stream().filter(song -> isDuplicate(song, dto)).findFirst();
        if (duplicate.isPresent()) {
            return Row.skipped(candidate.input(), "이미 등록된 곡입니다: " + duplicate.get().getTitle());
        }
        registered.add(songRepository.save(Song.builder()
                .title(dto.getTitle())
                .youtubeVideoId(dto.getYoutubeVideoId())
                .thumbnailUrl(dto.getThumbnailUrl())
                .artist(artist)
                .build()));
        return Row.added(candidate.input(), dto.getTitle());
    }

    // 같은 영상뿐 아니라 제목이 같은 다른 영상(MV와 음원 등)도 같은 곡으로 본다
    private static boolean isDuplicate(Song song, SaveSongDto dto) {
        return song.getYoutubeVideoId().equals(dto.getYoutubeVideoId())
                || SongTitleMatcher.isSameTitle(song.getTitle(), dto.getTitle());
    }
}
