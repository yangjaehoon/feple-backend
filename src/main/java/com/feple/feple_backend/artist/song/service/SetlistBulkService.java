package com.feple.feple_backend.artist.song.service;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.entity.ArtistFestivalSong;
import com.feple.feple_backend.artist.song.entity.Song;
import com.feple.feple_backend.artist.song.repository.ArtistFestivalSongRepository;
import com.feple.feple_backend.artist.song.repository.SongRepository;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.CsvLine;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 페스티벌 전체의 셋리스트를 "아티스트, 곡명, 곡명..." 줄로 한 번에 등록한다. 이미 등록된 곡 중에서
 * 제목으로 찾아 연결만 하며, 기존 셋리스트의 곡은 지우지 않는다(잘못 연결된 곡은 편집 화면에서 뺀다).
 * 곡이 추가된 셋리스트는 사람이 확인할 수 있도록 "검수 필요"로 표시한다.
 */
@Service
@RequiredArgsConstructor
public class SetlistBulkService {

    static final int MAX_LINES = 300;
    private static final int MAX_CANDIDATES_SHOWN = 5;

    private final ArtistRepository artistRepository;
    private final ArtistFestivalRepository artistFestivalRepository;
    private final ArtistFestivalSongRepository artistFestivalSongRepository;
    private final SongRepository songRepository;
    private final AdminReviewService adminReviewService;

    @Transactional
    public BulkResult addSongs(Long festivalId, String text, String sourceUrl) {
        List<CsvLine> lines = CsvLine.parse(text, MAX_LINES);
        Lineup lineup = loadLineup(festivalId);
        List<Row> rows = new ArrayList<>();
        for (CsvLine line : lines) {
            rows.addAll(addLine(line, lineup));
        }
        markNeedsReview(lineup, sourceUrl);
        return new BulkResult(rows);
    }

    /**
     * 한 아티스트의 한 페스티벌 셋리스트에 곡명 목록을 붙여 넣어 추가한다. 한 줄에 한 곡이 기본이고,
     * 줄 전체가 곡명과 맞지 않으면 쉼표·탭으로 나눈 여러 곡으로 본다(쉼표가 든 곡명도 그대로 붙여 넣을 수 있게).
     */
    @Transactional
    public BulkResult addSongsToAppearance(Long artistFestivalId, String text, String sourceUrl) {
        List<CsvLine> lines = CsvLine.parse(text, MAX_LINES);
        // 같은 내용이 동시에 두 번 제출돼도 뒤 요청이 앞 요청의 결과를 보고 건너뛰도록 먼저 잠근다
        ArtistFestival appearance = EntityLoader.getOrThrow(
                artistFestivalRepository::findByIdForUpdate, artistFestivalId, "페스티벌 참여 정보");
        List<Song> songs = songRepository.findByArtistIdInOrderByIdDesc(List.of(appearance.getArtistId()));
        Set<Long> registered = artistFestivalSongRepository.findByArtistFestivalId(artistFestivalId).stream()
                .map(ArtistFestivalSong::getSongId).collect(Collectors.toCollection(HashSet::new));
        Map<Long, Set<Long>> songIdsByAppearanceId = new HashMap<>();
        songIdsByAppearanceId.put(artistFestivalId, registered);
        Lineup lineup = new Lineup(Map.of(appearance.getArtist(), appearance),
                Map.of(appearance.getArtistId(), songs), songIdsByAppearanceId, new LinkedHashSet<>());
        List<Row> rows = new ArrayList<>();
        for (CsvLine line : lines) {
            // 한 아티스트의 공연이라 곡명만 적는다 — 실패한 줄을 입력칸에 다시 채워도 그대로 읽힌다
            titlesOf(line, songs).forEach(title -> rows.add(addSong(appearance, title, CsvLine.format(title), lineup)));
        }
        markNeedsReview(lineup, sourceUrl);
        return new BulkResult(rows);
    }

    private static List<String> titlesOf(CsvLine line, List<Song> songs) {
        String wholeLine = line.raw().strip();
        if (!SongTitleMatcher.find(wholeLine, songs).isEmpty()) return List.of(wholeLine);
        return line.fields().stream().filter(title -> !title.isEmpty()).toList();
    }

    private void markNeedsReview(Lineup lineup, String sourceUrl) {
        lineup.updatedAppearanceIds().forEach(appearanceId ->
                adminReviewService.markNeedsReview(AdminReviewTarget.SETLIST, appearanceId, sourceUrl));
    }

    private record Lineup(Map<Artist, ArtistFestival> appearances, Map<Long, List<Song>> songsByArtistId,
                          Map<Long, Set<Long>> songIdsByAppearanceId, Set<Long> updatedAppearanceIds) {}

    // 참여 행을 먼저 잠가, 같은 내용이 동시에 두 번 제출돼도 뒤 요청이 앞 요청의 결과를 보고 건너뛰게 한다.
    private Lineup loadLineup(Long festivalId) {
        artistFestivalRepository.lockByFestivalId(festivalId);
        Map<Artist, ArtistFestival> appearances = new LinkedHashMap<>();
        artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(festivalId)
                .forEach(af -> appearances.put(af.getArtist(), af));
        if (appearances.isEmpty()) {
            throw new InvalidRequestException("참여 아티스트가 없습니다. 먼저 라인업을 등록해주세요.");
        }
        List<Long> artistIds = appearances.keySet().stream().map(Artist::getId).toList();
        artistRepository.findWithAliasesByIdIn(artistIds); // 이름을 대조하며 별명을 한 명씩 조회하지 않도록
        Map<Long, List<Song>> songs = songRepository.findByArtistIdInOrderByIdDesc(artistIds).stream()
                .collect(Collectors.groupingBy(Song::getArtistId));
        Map<Long, Set<Long>> songIds = artistFestivalSongRepository.findByFestivalIdWithDetails(festivalId).stream()
                .collect(Collectors.groupingBy(ArtistFestivalSong::getArtistFestivalId,
                        Collectors.mapping(ArtistFestivalSong::getSongId, Collectors.toCollection(HashSet::new))));
        return new Lineup(appearances, songs, songIds, new LinkedHashSet<>());
    }

    private List<Row> addLine(CsvLine line, Lineup lineup) {
        List<String> titles = line.fields().stream().skip(1).filter(title -> !title.isEmpty()).toList();
        if (line.field(0).isEmpty() || titles.isEmpty()) {
            return List.of(Row.failed(line.raw(), "\"아티스트, 곡명\" 형식으로 입력해주세요."));
        }
        List<Artist> matched = ArtistNameMatcher.findExact(line.field(0), lineup.appearances().keySet());
        if (matched.size() != 1) {
            return List.of(Row.failed(line.raw(), matched.isEmpty()
                    ? "이 페스티벌의 참여 아티스트가 아닙니다: " + line.field(0)
                    : "이름이 같은 참여 아티스트가 여러 명입니다: " + line.field(0)));
        }
        ArtistFestival appearance = lineup.appearances().get(matched.get(0));
        // 곡마다 "아티스트, 곡명"으로 적는다 — 실패한 곡만 입력칸에 다시 채워도 그대로 읽힌다
        return titles.stream()
                .map(title -> addSong(appearance, title, CsvLine.format(line.field(0), title), lineup)).toList();
    }

    private Row addSong(ArtistFestival appearance, String title, String input, Lineup lineup) {
        List<Song> songs = lineup.songsByArtistId().getOrDefault(appearance.getArtistId(), List.of());
        List<Song> matched = SongTitleMatcher.find(title, songs);
        if (matched.isEmpty()) {
            return Row.failed(input, describeMissing(title, songs));
        }
        if (matched.size() > 1) {
            return Row.failed(input, "제목이 같은 곡이 여러 개입니다. 등록된 곡명 그대로 입력해주세요: " + describe(matched));
        }
        Song song = matched.get(0);
        Set<Long> registered = lineup.songIdsByAppearanceId()
                .computeIfAbsent(appearance.getId(), id -> new HashSet<>());
        if (!registered.add(song.getId())) {
            return Row.skipped(input, "이미 셋리스트에 있습니다: " + song.getTitle());
        }
        artistFestivalSongRepository.save(
                ArtistFestivalSong.builder().song(song).artistFestival(appearance).build());
        lineup.updatedAppearanceIds().add(appearance.getId());
        return Row.added(input, song.getTitle());
    }

    private static String describeMissing(String title, List<Song> songs) {
        List<Song> similar = SongTitleMatcher.findSimilar(title, songs);
        return similar.isEmpty()
                ? "등록된 곡 중에 없습니다. 곡 관리에서 먼저 추가해주세요."
                : "같은 제목의 곡이 없습니다. 비슷한 곡이 맞다면 등록된 곡명 그대로 입력해주세요: " + describe(similar);
    }

    private static String describe(List<Song> songs) {
        return songs.stream().limit(MAX_CANDIDATES_SHOWN).map(Song::getTitle).collect(Collectors.joining(" / "));
    }

    /** 저장 확인용 — 이 페스티벌 공연들의 셋리스트 곡 수 */
    @Transactional(readOnly = true)
    public int countSongsInFestival(Long festivalId) {
        return Math.toIntExact(artistFestivalSongRepository.countByFestivalId(festivalId));
    }

    /** 저장 확인용 — 이 공연의 셋리스트 곡 수 */
    @Transactional(readOnly = true)
    public int countSongsInAppearance(Long artistFestivalId) {
        return Math.toIntExact(artistFestivalSongRepository.countByArtistFestivalId(artistFestivalId));
    }
}
