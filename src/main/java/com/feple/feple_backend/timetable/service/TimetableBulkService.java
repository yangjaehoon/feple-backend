package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.artistfestival.service.LineupArtistResolver;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.CsvLine;
import com.feple.feple_backend.global.bulk.FestivalDateField;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.service.StageService;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.entity.PerformanceTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "날짜, 스테이지, 아티스트, 시작, 종료(선택)" 줄로 타임테이블을 한 번에 등록한다. 한 슬롯에 여러 팀이 서면
 * 아티스트 칸에 "A, B, C"처럼 적어 팀마다 같은 시간대의 공연으로 넣는다. 줄을 해석하는 일만 하고,
 * 저장은 짧은 트랜잭션으로 끝나도록 TimetableBulkWriter에 맡긴다. 선택하면 등록되지 않은 아티스트의 줄은
 * 실패로 두지 않고 후보 아티스트의 출연 기록으로 저장한다.
 */
@Service
@RequiredArgsConstructor
public class TimetableBulkService {

    static final int MAX_LINES = 200;
    private static final String HEADER_FIRST_COLUMN = "날짜";

    // STRICT가 아니면 시작 시간 24:00이 같은 날 0시로 바뀌어 그날 첫 공연이 돼 버린다
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("H:mm[:ss]").withResolverStyle(ResolverStyle.STRICT);
    private static final String END_OF_DAY = "24:00";
    // 한 슬롯에 서는 여러 팀을 아티스트 칸 하나에 적을 때 나누는 글자
    private static final char TEAM_SEPARATOR = ',';
    // 일괄 입력 폼의 체크박스 문구 — 실패 안내에서 같은 이름으로 가리킨다
    public static final String CREATE_MISSING_STAGES_LABEL = "등록되지 않은 스테이지는 새로 추가";

    private final TimetableService timetableService;
    private final StageService stageService;
    private final ArtistFestivalService artistFestivalService;
    private final ArtistRepository artistRepository;
    private final TimetableBulkWriter timetableBulkWriter;
    private final ArtistCandidateService artistCandidateService;

    /**
     * 일괄 입력 내용. createMissingStages면 등록되지 않은 스테이지를 새로 만든다 — 끄면 오타로 스테이지가
     * 생기지 않도록 등록된 스테이지만 받는다. saveUnregisteredAsCandidates면 등록되지 않은 아티스트의 줄을
     * 후보 출연 기록으로 저장한다.
     */
    public record BulkInput(String text, String sourceUrl, boolean createMissingStages,
                            boolean saveUnregisteredAsCandidates) {}

    private record Catalog(Festival festival, List<Stage> stages, LineupArtistResolver artists, BulkInput input) {}

    // 줄에 적힌 스테이지. isNew면 저장할 때 새로 만든다. 비어 있으면 스테이지 미지정이다.
    private record StageChoice(String name, boolean isNew) {
        static final StageChoice NONE = new StageChoice("", false);
    }

    /** 저장 확인용 — 타임테이블 공연과 후보 출연 기록 수(후보로 저장한 줄도 건수에 드러난다) */
    @Transactional(readOnly = true)
    public int countEntries(Long festivalId) {
        return timetableService.getEntries(festivalId).size() + artistCandidateService.countAppearancesInFestival(festivalId);
    }

    public BulkResult addEntries(Long festivalId, BulkInput input) {
        String sourceUrl = AdminReviewDto.requireValidSourceUrl(input.sourceUrl());
        List<CsvLine> lines = CsvLine.parse(input.text(), MAX_LINES).stream()
                .filter(line -> !line.field(0).equals(HEADER_FIRST_COLUMN)).toList();
        Catalog catalog = loadCatalog(festivalId, input);
        List<TimetableBulkWriter.Draft> drafts =
                lines.stream().flatMap(line -> toDrafts(line, catalog).stream()).toList();
        return new BulkResult(timetableBulkWriter.saveAll(festivalId, drafts, sourceUrl));
    }

    private Catalog loadCatalog(Long festivalId, BulkInput input) {
        return new Catalog(timetableService.getFestivalOrThrow(festivalId), stageService.getStages(festivalId),
                new LineupArtistResolver(artistRepository.findAllWithAliases(),
                        artistFestivalService.getArtistFestivals(festivalId).stream()
                                .map(ArtistFestivalResponseDto::getArtistId).collect(Collectors.toSet())),
                input);
    }

    // 아티스트 칸의 팀마다 공연 하나. 여러 팀이면 결과를 팀마다 "날짜, 스테이지, 아티스트, 시작, 종료" 한 줄로
    // 다시 써서 보여준다 — 실패한 팀만 입력칸에 다시 채워도 그대로 읽힌다.
    private static List<TimetableBulkWriter.Draft> toDrafts(CsvLine line, Catalog catalog) {
        List<String> artists;
        try {
            artists = artistNames(line, catalog);
        } catch (InvalidRequestException e) {
            return List.of(TimetableBulkWriter.Draft.rejected(Row.failed(line.raw(), e.getMessage())));
        }
        if (artists.size() == 1) return List.of(toDraft(line, artists.get(0), line.raw(), catalog));
        return artists.stream().map(artist -> toDraft(line, artist, lineFor(line, artist), catalog)).toList();
    }

    /**
     * 아티스트 칸에 적은 팀들. 쉼표가 든 이름도 있으므로 칸 전체가 등록된 아티스트면 한 팀으로 본다.
     * 따옴표 없이 "A, B, C"를 적으면 칸이 나뉘어 시작 시간 자리에 아티스트가 오므로, 묶어 적으라고 알린다.
     */
    private static List<String> artistNames(CsvLine line, Catalog catalog) {
        String text = line.field(2);
        if (text.isEmpty()) {
            throw new InvalidRequestException("아티스트를 입력해주세요.");
        }
        if (!isTime(line.field(3)) && line.fields().stream().skip(4).anyMatch(TimetableBulkService::isTime)) {
            throw new InvalidRequestException(
                    "한 슬롯에 여러 팀을 적을 때는 아티스트 칸을 \"A, B, C\"처럼 큰따옴표로 묶어주세요.");
        }
        if (text.indexOf(TEAM_SEPARATOR) < 0 || catalog.artists().resolve(text).isPresent()) return List.of(text);
        return Arrays.stream(text.split(String.valueOf(TEAM_SEPARATOR)))
                .map(String::strip).filter(name -> !name.isEmpty()).distinct().toList();
    }

    private static boolean isTime(String text) {
        try {
            LocalTime.parse(text, TIME);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    // 여러 팀 중 한 팀의 줄. 종료 시간을 비웠으면 그대로 비운다.
    private static String lineFor(CsvLine line, String artist) {
        String end = line.field(4);
        return end.isEmpty() ? CsvLine.format(line.field(0), line.field(1), artist, line.field(3))
                : CsvLine.format(line.field(0), line.field(1), artist, line.field(3), end);
    }

    private static TimetableBulkWriter.Draft toDraft(CsvLine line, String artistText, String input, Catalog catalog) {
        try {
            TimetableEntryRequestDto request = new TimetableEntryRequestDto();
            Festival festival = catalog.festival();
            request.setFestivalDate(FestivalDateField.parse(line.field(0), festival.getStartDate(), festival.getEndDate()));
            StageChoice stage = findStage(line.field(1), catalog);
            request.setStageName(stage.name());
            Optional<Artist> artist = findArtist(artistText, catalog);
            request.setArtistName(artist.map(Artist::getName).orElse(artistText));
            request.setStartTime(parseStartTime(line.field(3)));
            request.setEndTime(parseEndTime(line.field(4)));
            PerformanceTime time = PerformanceTime.of(request.getStartTime(), request.getEndTime());
            if (artist.isEmpty()) {
                return TimetableBulkWriter.Draft.candidate(request, stage.isNew(),
                        Row.candidate(input, describeSlot(request, time, stage)));
            }
            return new TimetableBulkWriter.Draft(artist.get().getId(), request, stage.isNew(),
                    Row.added(input, request.getArtistName() + " · " + describeSlot(request, time, stage)));
        } catch (InvalidRequestException e) {
            return TimetableBulkWriter.Draft.rejected(Row.failed(input, e.getMessage()));
        }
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

    // 등록된 스테이지와 대소문자·공백을 무시하고 비교한다. 비워 두면 스테이지 미지정이다.
    private static StageChoice findStage(String text, Catalog catalog) {
        if (text.isEmpty()) return StageChoice.NONE;
        String normalized = ArtistNameMatcher.normalize(text);
        List<String> matched = catalog.stages().stream().map(Stage::getName)
                .filter(name -> ArtistNameMatcher.normalize(name).equals(normalized)).toList();
        if (matched.size() > 1) {
            throw new InvalidRequestException("이름이 같은 스테이지가 여러 개입니다. 하나만 남기고 삭제해주세요: " + text);
        }
        return matched.isEmpty() ? newStage(text, catalog) : new StageChoice(matched.get(0), false);
    }

    private static StageChoice newStage(String text, Catalog catalog) {
        if (!catalog.input().createMissingStages()) {
            String registered = catalog.stages().isEmpty() ? "없음"
                    : catalog.stages().stream().map(Stage::getName).collect(Collectors.joining(", "));
            throw new InvalidRequestException("등록되지 않은 스테이지입니다: " + text + " (등록된 스테이지: " + registered
                    + "). \"" + CREATE_MISSING_STAGES_LABEL + "\"를 선택하면 함께 추가합니다.");
        }
        if (text.length() > StageService.MAX_NAME_LENGTH) {
            throw new InvalidRequestException("스테이지 이름은 " + StageService.MAX_NAME_LENGTH + "자 이하여야 합니다: " + text);
        }
        return new StageChoice(text, true);
    }

    // 비어 있으면 등록되지 않은 아티스트를 후보로 저장한다는 뜻이다(선택하지 않았으면 그 줄을 거부한다)
    private static Optional<Artist> findArtist(String text, Catalog catalog) {
        if (text.isEmpty()) {
            throw new InvalidRequestException("아티스트를 입력해주세요.");
        }
        Optional<Artist> artist = catalog.artists().resolve(text);
        if (artist.isEmpty() && !catalog.input().saveUnregisteredAsCandidates()) {
            throw new InvalidRequestException(ArtistCandidateService.unregisteredMessage(text));
        }
        return artist;
    }

    // 결과 표에 보일 공연 시간·스테이지
    private static String describeSlot(TimetableEntryRequestDto request, PerformanceTime time, StageChoice choice) {
        // 새로 만든 스테이지는 오타일 수 있으니 결과에서 눈에 띄게 알린다
        String stage = choice.name().isEmpty() ? "스테이지 미지정"
                : choice.name() + (choice.isNew() ? " (새 스테이지)" : "");
        return request.getFestivalDate() + " " + time.start() + " ~ " + time.end()
                + (time.estimated() ? " (종료 추정)" : "") + " · " + stage;
    }
}
