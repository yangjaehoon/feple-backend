package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.CsvLine;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.service.StageService;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.entity.PerformanceTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * "날짜, 스테이지, 아티스트, 시작, 종료(선택)" 줄로 타임테이블을 한 번에 등록한다. 줄을 해석하는 일만 하고,
 * 저장은 짧은 트랜잭션으로 끝나도록 TimetableBulkWriter에 맡긴다.
 */
@Service
@RequiredArgsConstructor
public class TimetableBulkService {

    static final int MAX_LINES = 200;
    private static final String HEADER_FIRST_COLUMN = "날짜";

    // 2026-08-07, 2026.8.7, 2026/8/7을 모두 받는다. STRICT라 2월 30일처럼 없는 날짜는 거부한다.
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("u-M-d").withResolverStyle(ResolverStyle.STRICT);
    // STRICT가 아니면 시작 시간 24:00이 같은 날 0시로 바뀌어 그날 첫 공연이 돼 버린다
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("H:mm[:ss]").withResolverStyle(ResolverStyle.STRICT);
    private static final String END_OF_DAY = "24:00";

    private final TimetableService timetableService;
    private final StageService stageService;
    private final ArtistFestivalService artistFestivalService;
    private final ArtistRepository artistRepository;
    private final TimetableBulkWriter timetableBulkWriter;

    private record Catalog(Festival festival, List<Stage> stages, List<Artist> artists, Set<Long> lineupArtistIds) {}

    public BulkResult addEntries(Long festivalId, String text, String sourceUrl) {
        List<CsvLine> lines = CsvLine.parse(text, MAX_LINES).stream()
                .filter(line -> !line.field(0).equals(HEADER_FIRST_COLUMN)).toList();
        Catalog catalog = loadCatalog(festivalId);
        List<TimetableBulkWriter.Draft> drafts = lines.stream().map(line -> toDraft(line, catalog)).toList();
        return new BulkResult(timetableBulkWriter.saveAll(festivalId, drafts, sourceUrl));
    }

    private Catalog loadCatalog(Long festivalId) {
        return new Catalog(timetableService.getFestivalOrThrow(festivalId), stageService.getStages(festivalId),
                artistRepository.findAllWithAliases(),
                artistFestivalService.getArtistFestivals(festivalId).stream()
                        .map(ArtistFestivalResponseDto::getArtistId).collect(Collectors.toSet()));
    }

    private static TimetableBulkWriter.Draft toDraft(CsvLine line, Catalog catalog) {
        try {
            TimetableEntryRequestDto request = new TimetableEntryRequestDto();
            request.setFestivalDate(parseDate(line.field(0), catalog.festival()));
            request.setStageName(findStageName(line.field(1), catalog.stages()));
            Artist artist = findArtist(line.field(2), catalog);
            request.setArtistName(artist.getName());
            request.setStartTime(parseStartTime(line.field(3)));
            request.setEndTime(parseEndTime(line.field(4)));
            PerformanceTime time = PerformanceTime.of(request.getStartTime(), request.getEndTime());
            return new TimetableBulkWriter.Draft(artist.getId(), request, Row.added(line.raw(), describe(request, time)));
        } catch (InvalidRequestException e) {
            return TimetableBulkWriter.Draft.rejected(Row.failed(line.raw(), e.getMessage()));
        }
    }

    private static LocalDate parseDate(String text, Festival festival) {
        LocalDate date;
        try {
            date = LocalDate.parse(text.replaceAll("[./]", "-"), DATE);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("날짜는 2026-08-07 형식으로 입력해주세요: " + text);
        }
        boolean beforeStart = festival.getStartDate() != null && date.isBefore(festival.getStartDate());
        boolean afterEnd = festival.getEndDate() != null && date.isAfter(festival.getEndDate());
        if (beforeStart || afterEnd) {
            throw new InvalidRequestException("페스티벌 기간이 아닌 날짜입니다: " + text);
        }
        return date;
    }

    private static LocalTime parseStartTime(String text) {
        try {
            return LocalTime.parse(text, TIME);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("시작 시간은 00:00~23:59 사이로 입력해주세요: " + text);
        }
    }

    // 종료 시간의 24:00은 자정(다음 날 0시)으로 받는다. 비어 있으면 저장할 때 기본 공연 시간으로 계산한다.
    private static LocalTime parseEndTime(String text) {
        if (text.isEmpty()) return null;
        if (text.equals(END_OF_DAY)) return LocalTime.MIDNIGHT;
        try {
            return LocalTime.parse(text, TIME);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("종료 시간은 00:00~24:00 사이로 입력해주세요: " + text);
        }
    }

    // 오타로 새 스테이지가 생기지 않도록 등록된 스테이지만 받는다. 비워 두면 스테이지 미지정이다.
    private static String findStageName(String text, List<Stage> stages) {
        if (text.isEmpty()) return "";
        String normalized = ArtistNameMatcher.normalize(text);
        List<String> names = stages.stream().map(Stage::getName).toList();
        List<String> matched = names.stream()
                .filter(name -> ArtistNameMatcher.normalize(name).equals(normalized)).toList();
        if (matched.isEmpty()) {
            throw new InvalidRequestException("등록되지 않은 스테이지입니다: " + text
                    + " (등록된 스테이지: " + String.join(", ", names) + ")");
        }
        if (matched.size() > 1) {
            throw new InvalidRequestException("이름이 같은 스테이지가 여러 개입니다. 하나만 남기고 삭제해주세요: " + text);
        }
        return matched.get(0);
    }

    private static Artist findArtist(String text, Catalog catalog) {
        List<Artist> matched = ArtistNameMatcher.findExact(text, catalog.artists());
        if (matched.isEmpty()) {
            throw new InvalidRequestException("등록되지 않은 아티스트입니다. 먼저 아티스트를 등록해주세요: " + text);
        }
        return matched.size() == 1 && !hasNamesake(matched.get(0), catalog) ? matched.get(0)
                : findInLineup(text, matched, catalog);
    }

    // 영문명·별명으로 한 명을 찾았더라도 이름이 같은 다른 아티스트가 있을 수 있다. 타임테이블은 이름으로
    // 라인업과 연결되므로, 이럴 때는 그 이름으로 라인업에 있는 아티스트가 한 명이고 바로 그 사람이어야 한다.
    private static Artist findInLineup(String text, List<Artist> matched, Catalog catalog) {
        List<Artist> inLineup = matched.stream()
                .flatMap(artist -> namesakes(artist, catalog)).distinct()
                .filter(artist -> catalog.lineupArtistIds().contains(artist.getId())).toList();
        if (inLineup.size() != 1 || !matched.contains(inLineup.get(0))) {
            throw new InvalidRequestException(
                    "이름이 같은 아티스트가 여러 명입니다. 출연하는 한 명만 라인업에 먼저 추가해주세요: " + text);
        }
        return inLineup.get(0);
    }

    private static boolean hasNamesake(Artist artist, Catalog catalog) {
        return namesakes(artist, catalog).count() > 1;
    }

    // 자기 자신을 포함해 이름이 같은 아티스트
    private static Stream<Artist> namesakes(Artist artist, Catalog catalog) {
        String name = ArtistNameMatcher.normalize(artist.getName());
        return catalog.artists().stream().filter(other -> ArtistNameMatcher.normalize(other.getName()).equals(name));
    }

    private static String describe(TimetableEntryRequestDto request, PerformanceTime time) {
        String stage = request.getStageName().isEmpty() ? "스테이지 미지정" : request.getStageName();
        return request.getArtistName() + " · " + request.getFestivalDate() + " " + time.start() + " ~ " + time.end()
                + (time.estimated() ? " (종료 추정)" : "") + " · " + stage;
    }
}
