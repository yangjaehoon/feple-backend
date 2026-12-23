package com.feple.feple_backend.artist.song.service;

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
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.QueryResultMapper;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
@RequiredArgsConstructor
public class SongServiceImpl implements SongService, SongAdminService, SetlistAdminService {

    private final SongRepository songRepository;
    private final ArtistRepository artistRepository;
    private final ArtistFestivalRepository artistFestivalRepository;
    private final ArtistFestivalSongRepository artistFestivalSongRepository;
    private final YoutubeSearchService youtubeSearchService;
    private final FileStorageService fileStorageService;
    private final TransactionOperations transactionOperations;

    private static final String ERR_DUPLICATE_VIDEO = "이 아티스트에 이미 등록된 영상입니다.";

    @Override
    @Transactional(readOnly = true)
    public List<SongResponseDto> getSongsByArtistId(Long artistId) {
        List<Song> songs = songRepository.findByArtistIdOrderByIdDesc(artistId);
        if (songs.isEmpty()) return List.of();

        // 한 번의 쿼리로 전체 카운트 조회
        Map<Long, Long> countMap = QueryResultMapper.toLongMap(
                artistFestivalSongRepository.countGroupedBySongForArtist(artistId));

        return toSortedSongDtos(songs, countMap);
    }

    private List<SongResponseDto> toSortedSongDtos(List<Song> songs, Map<Long, Long> countMap) {
        return songs.stream()
                .map(song -> {
                    int count = countMap.getOrDefault(song.getId(), 0L).intValue();
                    return SongResponseDto.from(song, count, List.of());
                })
                .sorted(Comparator.comparingInt(SongResponseDto::getFestivalCount).reversed()
                        .thenComparing(SongResponseDto::getTitle))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SongFestivalDto> getSongFestivals(Long songId) {
        return artistFestivalSongRepository.findBySongIdWithFestival(songId)
                .stream()
                .map(afs -> SongFestivalDto.builder()
                            .festivalId(afs.getFestivalId())
                            .festivalTitle(afs.getFestivalTitle())
                            .startDate(afs.getFestivalStartDate() != null ? afs.getFestivalStartDate().toString() : null)
                            .build())
                .toList();
    }

    @Override
    public List<YoutubeVideoDto> searchYoutube(String artistName, String query) {
        return youtubeSearchService.search(artistName, query);
    }

    @Override
    public YoutubeVideoDto previewVideo(String videoUrlOrId) {
        String videoId = YoutubeVideoId.extract(videoUrlOrId).orElseThrow(() ->
                new InvalidRequestException("YouTube URL이나 영상 ID가 아닙니다. 주소를 확인해주세요."));
        YoutubeVideoDto video = youtubeSearchService.fetchVideos(List.of(videoId)).get(videoId);
        if (video == null) {
            throw new InvalidRequestException("YouTube에 없는 영상입니다. 삭제됐거나 비공개일 수 있습니다.");
        }
        return video;
    }

    @Override
    @Transactional
    public SongResponseDto saveSong(Long artistId, SaveSongDto dto) {
        return trySaveSong(artistId, dto)
                .map(SongResponseDto::from)
                .orElseThrow(() -> new InvalidRequestException("이미 등록된 곡입니다."));
    }

    @Override
    @Transactional
    public Optional<SongResponseDto> saveSongIfAbsent(Long artistId, SaveSongDto dto) {
        return trySaveSong(artistId, dto).map(SongResponseDto::from);
    }

    private Optional<Song> trySaveSong(Long artistId, SaveSongDto dto) {
        // 응답이 늦어 같은 곡이 두 번 제출돼도 뒤 요청이 유니크 제약 오류가 아닌 중복 안내로 끝나게 잠근다
        Artist artist = EntityLoader.getOrThrow(artistRepository::findByIdForUpdate, artistId, "아티스트");
        if (songRepository.existsByYoutubeVideoIdAndArtistId(dto.getYoutubeVideoId(), artistId)) {
            return Optional.empty();
        }
        return Optional.of(songRepository.save(buildSong(artist, dto)));
    }

    private Song buildSong(Artist artist, SaveSongDto dto) {
        return Song.builder()
                .title(dto.getTitle())
                .youtubeVideoId(dto.getYoutubeVideoId())
                .thumbnailUrl(dto.getThumbnailUrl())
                .artist(artist)
                .build();
    }

    // 영상을 바꿀 때 YouTube를 부르므로 그 조회는 트랜잭션 밖에서 먼저 끝낸다(응답을 기다리며 DB 연결을 잡지 않게).
    // 반영은 짧은 트랜잭션에서 곡 등록(trySaveSong)과 같은 아티스트 행 잠금을 잡고, 중복 영상을 다시 확인한 뒤 한다.
    @Override
    public void updateSong(Long artistId, Long songId, UpdateSongDto dto) {
        Song before = findArtistSong(artistId, songId);
        Optional<YoutubeVideoDto> newVideo = dto.hasVideoUrl() ? findReplacementVideo(before, dto.getVideoUrl()) : Optional.empty();
        try {
            transactionOperations.executeWithoutResult(status -> applySongUpdate(artistId, songId, dto.getTitle().strip(), newVideo));
        } catch (DataIntegrityViolationException e) {
            // 잠금 밖에서 들어온 같은 영상 등록과 겹친 경우 — 유니크 제약 오류 대신 중복 안내로 돌려준다
            throw new InvalidRequestException(ERR_DUPLICATE_VIDEO);
        }
    }

    // 지금과 같은 영상이면 YouTube를 다시 부르지 않고 빈 값을 돌려준다
    private Optional<YoutubeVideoDto> findReplacementVideo(Song song, String videoUrl) {
        if (YoutubeVideoId.extract(videoUrl).filter(song.getYoutubeVideoId()::equals).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(previewVideo(videoUrl));
    }

    private void applySongUpdate(Long artistId, Long songId, String title, Optional<YoutubeVideoDto> newVideo) {
        EntityLoader.getOrThrow(artistRepository::findByIdForUpdate, artistId, "아티스트");
        Song song = findArtistSong(artistId, songId);
        newVideo.filter(video -> !video.getVideoId().equals(song.getYoutubeVideoId())).ifPresent(video -> {
            if (songRepository.existsByYoutubeVideoIdAndArtistId(video.getVideoId(), artistId)) {
                throw new InvalidRequestException(ERR_DUPLICATE_VIDEO);
            }
            song.changeVideo(video.getVideoId(), video.getThumbnailUrl());
        });
        song.rename(title);
        songRepository.save(song);
    }

    @Override
    @Transactional
    public void deleteSong(Long artistId, Long songId) {
        songRepository.delete(findArtistSong(artistId, songId));
    }

    private Song findArtistSong(Long artistId, Long songId) {
        Song song = EntityLoader.getOrThrow(songRepository::findById, songId, "곡");
        if (!song.getArtistId().equals(artistId)) {
            throw new InvalidRequestException("해당 아티스트의 곡이 아닙니다.");
        }
        return song;
    }

    @Override
    @Transactional(readOnly = true)
    public List<FestivalSetlistEntryDto> getFestivalSetlist(Long festivalId) {
        List<ArtistFestival> artistFestivals =
                artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(festivalId);
        if (artistFestivals.isEmpty()) return List.of();

        Map<Long, List<SongResponseDto>> songsByAfId = groupSongsByArtistFestivalId(
                artistFestivalSongRepository.findByFestivalIdWithDetails(festivalId));
        Map<Long, List<SongResponseDto>> predictedSongsByArtistId =
                fetchPredictedSongsByArtist(artistFestivals, songsByAfId);

        return artistFestivals.stream()
                .map(af -> buildSetlistEntry(af, songsByAfId.get(af.getId()), predictedSongsByArtistId))
                .toList();
    }

    // 관리자가 실제 셋리스트를 등록하지 않은 아티스트들의 "평소 곡"을 한 번에 배치
    // 조회한다 — 아티스트별로 개별 쿼리를 날리면 라인업 규모만큼 N+1이 발생한다.
    private Map<Long, List<SongResponseDto>> fetchPredictedSongsByArtist(
            List<ArtistFestival> artistFestivals, Map<Long, List<SongResponseDto>> songsByAfId) {
        List<Long> predictedArtistIds = artistFestivals.stream()
                .filter(af -> isEmpty(songsByAfId.get(af.getId())))
                .map(ArtistFestival::getArtistId)
                .distinct()
                .toList();
        if (predictedArtistIds.isEmpty()) return Map.of();

        List<Song> songs = songRepository.findByArtistIdInOrderByIdDesc(predictedArtistIds);
        if (songs.isEmpty()) return Map.of();

        Map<Long, Long> countMap = QueryResultMapper.toLongMap(
                artistFestivalSongRepository.countGroupedBySongForArtists(predictedArtistIds));

        Map<Long, List<Song>> songsByArtistId = songs.stream()
                .collect(Collectors.groupingBy(Song::getArtistId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, List<SongResponseDto>> result = new HashMap<>();
        songsByArtistId.forEach((artistId, artistSongs) ->
                result.put(artistId, toSortedSongDtos(artistSongs, countMap)));
        return result;
    }

    private boolean isEmpty(List<SongResponseDto> songs) {
        return songs == null || songs.isEmpty();
    }

    // 관리자가 이 공연의 실제 셋리스트를 등록하지 않았으면, 아티스트가 평소 부르는
    // 곡(공연 횟수 많은 순)으로 대체해 보여준다 — 화면이 항상 비어 보이지 않도록.
    private FestivalSetlistEntryDto buildSetlistEntry(
            ArtistFestival af, List<SongResponseDto> actualSongs, Map<Long, List<SongResponseDto>> predictedSongsByArtistId) {
        boolean hasActualSetlist = !isEmpty(actualSongs);
        List<SongResponseDto> songs = hasActualSetlist
                ? actualSongs
                : predictedSongsByArtistId.getOrDefault(af.getArtistId(), List.of());
        return FestivalSetlistEntryDto.builder()
                .artistFestivalId(af.getId())
                .artistId(af.getArtistId())
                .artistName(af.getArtistName())
                .artistNameEn(af.getArtistNameEn())
                .profileImageUrl(fileStorageService.buildUrl(af.getArtistProfileImageKey()))
                .songs(songs)
                .build();
    }

    private Map<Long, List<SongResponseDto>> groupSongsByArtistFestivalId(List<ArtistFestivalSong> afSongs) {
        Map<Long, List<SongResponseDto>> songsByAfId = new HashMap<>();
        for (ArtistFestivalSong afs : afSongs) {
            songsByAfId.computeIfAbsent(afs.getArtistFestivalId(), k -> new ArrayList<>())
                       .add(SongResponseDto.from(afs.getSong()));
        }
        return songsByAfId;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Integer> getSetlistCounts(List<Long> artistFestivalIds) {
        if (artistFestivalIds.isEmpty()) return Map.of();
        return QueryResultMapper.toIntMap(
                artistFestivalSongRepository.countGroupedByArtistFestivalIds(artistFestivalIds));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtistFestivalSong> getSetlist(Long artistFestivalId) {
        return artistFestivalSongRepository.findByArtistFestivalId(artistFestivalId);
    }

    @Override
    @Transactional
    public void updateSetlist(Long festivalId, Long artistFestivalId, Set<Long> songIds) {
        ArtistFestival artistFestival = EntityLoader.getOrThrow(
                artistFestivalRepository::findById, artistFestivalId, "아티스트 페스티벌");
        if (!artistFestival.getFestivalId().equals(festivalId)) {
            throw new InvalidRequestException("해당 아티스트는 이 페스티벌에 참여하지 않습니다.");
        }
        doSaveSetlist(artistFestival, songIds);
    }

    @Override
    @Transactional
    public void saveSetlist(Long artistFestivalId, Set<Long> songIds) {
        ArtistFestival artistFestival = EntityLoader.getOrThrow(
                artistFestivalRepository::findByIdForUpdate, artistFestivalId, "아티스트 페스티벌");
        doSaveSetlist(artistFestival, songIds);
    }

    private void doSaveSetlist(ArtistFestival artistFestival, Set<Long> songIds) {
        artistFestivalSongRepository.deleteByArtistFestivalId(artistFestival.getId());
        if (songIds == null || songIds.isEmpty()) return;
        List<Song> songs = songRepository.findAllById(songIds);
        // 폼 파라미터 조작으로 다른 아티스트의 곡이 이 라인업의 셋리스트로 저장되지 않게 한다
        // (deleteSong과 동일한 소유 검증).
        Long artistId = artistFestival.getArtistId();
        if (songs.stream().anyMatch(song -> !song.getArtistId().equals(artistId))) {
            throw new InvalidRequestException("해당 아티스트의 곡이 아닙니다.");
        }
        List<ArtistFestivalSong> setlist = songs.stream()
                .map(song -> ArtistFestivalSong.builder()
                        .song(song)
                        .artistFestival(artistFestival)
                        .build())
                .toList();
        artistFestivalSongRepository.saveAll(setlist);
    }
}
