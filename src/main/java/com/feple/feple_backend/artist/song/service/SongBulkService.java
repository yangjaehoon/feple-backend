package com.feple.feple_backend.artist.song.service;

import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.artist.song.dto.SaveSongDto;
import com.feple.feple_backend.artist.song.dto.YoutubeVideoDto;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.CsvLine;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** 한 줄에 하나씩 적은 YouTube URL(선택: 곡명)을 미리보기 없이 바로 곡으로 등록한다. */
@Service
@RequiredArgsConstructor
public class SongBulkService {

    static final int MAX_LINES = 100;
    private static final int MAX_TITLE_LENGTH = 200;

    private static final Pattern URL = Pattern.compile("https?://[^\\s,]+");
    private static final Pattern ID_THEN_TITLE = Pattern.compile("^(\\S+?)(?:[\\s,]+(.*))?$");
    private static final String NO_VIDEO = "YouTube URL이나 영상 ID를 찾지 못했습니다.";

    private final YoutubeSearchService youtubeSearchService;
    private final SongBulkWriter songBulkWriter;
    private final TransactionOperations transactionOperations;

    // 트랜잭션을 걸지 않는다 — YouTube 응답을 기다리는 동안 DB 커넥션을 붙잡지 않기 위해
    // 조회를 모두 끝낸 뒤 저장만 SongBulkWriter의 짧은 트랜잭션에 맡긴다.
    public BulkResult registerSongs(Long artistId, String text) {
        return new BulkResult(songBulkWriter.saveAll(artistId, prepare(text)));
    }

    /**
     * 저장하지 않고 결과만 본다. YouTube 조회는 트랜잭션 밖에서 하고, 저장 단계만 되돌릴 트랜잭션에서 실행한다.
     * 확인 뒤 저장할 때 YouTube를 한 번 더 조회한다(영상 50개당 1단위라 할당량 부담은 작다).
     */
    public BulkResult previewSongs(Long artistId, String text) {
        List<SongBulkWriter.Candidate> candidates = prepare(text);
        return new BulkResult(BulkInputRunner.previewInRolledBackTransaction(transactionOperations,
                () -> songBulkWriter.saveAll(artistId, candidates)));
    }

    private List<SongBulkWriter.Candidate> prepare(String text) {
        List<SongLine> lines = CsvLine.parse(text, MAX_LINES).stream().map(SongLine::parse).toList();
        Map<String, YoutubeVideoDto> videos = youtubeSearchService.fetchVideos(
                lines.stream().map(SongLine::videoId).filter(Objects::nonNull).distinct().toList());
        return lines.stream().map(line -> toCandidate(line, videos)).toList();
    }

    private static SongBulkWriter.Candidate toCandidate(SongLine line, Map<String, YoutubeVideoDto> videos) {
        if (line.problem() != null) {
            return SongBulkWriter.Candidate.rejected(Row.failed(line.raw(), line.problem()));
        }
        YoutubeVideoDto video = videos.get(line.videoId());
        if (video == null) {
            return SongBulkWriter.Candidate.rejected(
                    Row.failed(line.raw(), "YouTube에 없는 영상입니다. 삭제됐거나 비공개일 수 있습니다."));
        }
        String title = line.title().isEmpty() ? video.getTitle() : line.title();
        if (title.length() > MAX_TITLE_LENGTH) {
            return SongBulkWriter.Candidate.rejected(
                    Row.failed(line.raw(), "곡명은 " + MAX_TITLE_LENGTH + "자 이하여야 합니다."));
        }
        SaveSongDto song = new SaveSongDto();
        song.setYoutubeVideoId(video.getVideoId());
        song.setTitle(title);
        song.setThumbnailUrl(video.getThumbnailUrl());
        return new SongBulkWriter.Candidate(line.raw(), song, null);
    }

    /** "URL", "URL, 곡명", "곡명, URL"을 모두 받는다. 영상 ID만 적을 때는 ID가 먼저 와야 한다. */
    record SongLine(String raw, String videoId, String title, String problem) {

        static SongLine parse(CsvLine line) {
            // 따옴표는 CsvLine이 풀어 주고, 따옴표 없이 적은 "하나, 둘" 같은 곡명은 다시 이어 붙인다
            String text = line.fields().stream().filter(field -> !field.isEmpty()).collect(Collectors.joining(", "));
            Matcher url = URL.matcher(text);
            if (url.find()) {
                String title = trim(text.substring(0, url.start()) + " " + text.substring(url.end()));
                return URL.matcher(title).find() ? rejected(line, "한 줄에 URL을 하나만 적어주세요.")
                        : of(line, url.group(), title);
            }
            Matcher id = ID_THEN_TITLE.matcher(text);
            return id.matches() ? of(line, id.group(1), trim(Optional.ofNullable(id.group(2)).orElse("")))
                    : rejected(line, NO_VIDEO);
        }

        private static SongLine of(CsvLine line, String urlOrId, String title) {
            return YoutubeVideoId.extract(urlOrId)
                    .map(videoId -> new SongLine(line.raw(), videoId, title, null))
                    .orElseGet(() -> rejected(line, NO_VIDEO));
        }

        private static SongLine rejected(CsvLine line, String problem) {
            return new SongLine(line.raw(), null, "", problem);
        }

        private static String trim(String text) {
            return text.replaceAll("^[\\s,]+|[\\s,]+$", "");
        }
    }
}
