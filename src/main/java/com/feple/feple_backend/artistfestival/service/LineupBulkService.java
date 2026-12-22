package com.feple.feple_backend.artistfestival.service;

import com.feple.feple_backend.admin.review.AdminReviewDto;
import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistcandidate.dto.AppearanceFields;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.artistcandidate.service.CandidateAppearanceBatch;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.CsvLine;
import com.feple.feple_backend.global.bulk.FestivalDateField;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "날짜, 아티스트" 줄로 라인업을 한 번에 등록한다. 타임테이블이 나오기 전, 라인업만 발표된 시기에 쓴다.
 * 날짜를 비우면 날짜 미정으로 넣는다. 선택하면 등록되지 않은 아티스트의 줄은 후보 출연 기록으로 저장한다.
 */
@Service
@RequiredArgsConstructor
public class LineupBulkService {

    static final int MAX_LINES = 200;
    private static final String HEADER_FIRST_COLUMN = "날짜";
    private static final String HEADER_NAME_ONLY = "아티스트";
    // 날짜별로 묶어 붙여 넣을 때의 "2026-08-07" 같은 제목 줄 — 이름만 적은 줄로 읽으면 날짜가 후보 이름이 된다
    private static final Pattern DATE_ONLY = Pattern.compile("\\d{4}[-./]\\d{1,2}[-./]\\d{1,2}\\.?");
    private static final String UNDATED = "날짜 미정";

    private final FestivalRepository festivalRepository;
    private final ArtistRepository artistRepository;
    private final ArtistFestivalService artistFestivalService;
    private final ArtistCandidateService artistCandidateService;
    private final AdminReviewService adminReviewService;

    public record BulkInput(String text, String sourceUrl, boolean saveUnregisteredAsCandidates) {}

    // 한 줄을 해석한 결과. artist가 없으면 후보로 저장할 줄이다.
    private record Draft(CsvLine line, LocalDate date, String name, Artist artist) {

        boolean isCandidate() {
            return artist == null;
        }
    }

    /**
     * 페스티벌 행을 먼저 잠근다 — 같은 내용이 두 번 제출돼도 뒤 요청은 앞 요청이 저장한 라인업을 보고 건너뛴다.
     * 해석은 메모리에서 끝나므로 한 트랜잭션으로 처리한다.
     */
    @Transactional
    public BulkResult addLineup(Long festivalId, BulkInput input) {
        String sourceUrl = AdminReviewDto.requireValidSourceUrl(input.sourceUrl());
        List<CsvLine> lines = CsvLine.parse(input.text(), MAX_LINES).stream()
                .filter(line -> !isHeader(line)).toList();
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌");
        Map<Long, Set<LocalDate>> lineup = currentLineup(festivalId);
        Session session = new Session(festival, new BulkInput(input.text(), sourceUrl, input.saveUnregisteredAsCandidates()),
                new LineupArtistResolver(artistRepository.findAllWithAliases(), lineup.keySet()),
                new LineupChanges(lineup));
        List<Row> rows = lines.stream().map(session::toRow).toList();
        LineupChanges changes = session.changes();
        if (changes.hasAny()) {
            artistFestivalService.linkArtistsToFestival(festivalId, changes.artistIds(), changes.datesByArtistId());
            adminReviewService.markNeedsReview(AdminReviewTarget.LINEUP, festivalId, sourceUrl);
        }
        return new BulkResult(rows);
    }

    /**
     * 저장 확인용 — 라인업 출연(아티스트·날짜, 날짜 없는 아티스트는 1건)과 후보 출연 기록 수. 일괄 입력이 쓰는 것을
     * 그대로 세서, 출연일만 추가한 줄이나 후보로 저장한 줄도 건수에 드러난다.
     */
    @Transactional(readOnly = true)
    public int countLineupEntries(Long festivalId) {
        int appearances = currentLineup(festivalId).values().stream().mapToInt(dates -> Math.max(1, dates.size())).sum();
        return appearances + artistCandidateService.countAppearancesInFestival(festivalId);
    }

    private static boolean isHeader(CsvLine line) {
        return line.field(0).equals(HEADER_FIRST_COLUMN)
                || (line.fields().size() == 1 && line.field(0).equals(HEADER_NAME_ONLY));
    }

    // 아티스트 id → 이미 등록된 출연일(라인업에 있으면 날짜가 없어도 키가 있다)
    private Map<Long, Set<LocalDate>> currentLineup(Long festivalId) {
        Map<Long, Set<LocalDate>> lineup = new HashMap<>();
        for (ArtistFestivalResponseDto entry : artistFestivalService.getArtistFestivals(festivalId)) {
            Set<LocalDate> dates = lineup.computeIfAbsent(entry.getArtistId(), id -> new HashSet<>());
            Optional.ofNullable(entry.getPerformanceDates()).orElse(List.of()).stream()
                    .filter(Objects::nonNull).map(LocalDate::parse).forEach(dates::add);
        }
        return lineup;
    }

    private static String dateLabel(LocalDate date) {
        return date == null ? UNDATED : date.toString();
    }

    /** 라인업에 더할 아티스트와 출연일. 같은 입력 안의 중복 줄도 건너뛴다. */
    private static final class LineupChanges {

        private final Map<Long, Set<LocalDate>> lineup;
        private final Map<Long, List<LocalDate>> added = new LinkedHashMap<>();

        LineupChanges(Map<Long, Set<LocalDate>> lineup) {
            this.lineup = lineup;
        }

        Row add(Draft draft) {
            Artist artist = draft.artist();
            Set<LocalDate> dates = lineup.get(artist.getId());
            boolean listed = dates != null;
            // 날짜 미정 줄은 라인업에 이미 있으면 더할 것이 없고, 날짜가 있는 줄은 그 날짜가 이미 있으면 건너뛴다
            if (listed && (draft.date() == null || dates.contains(draft.date()))) {
                return Row.skipped(draft.line().raw(), "이미 라인업에 있습니다: " + artist.getName()
                        + " · " + dateLabel(draft.date()));
            }
            lineup.computeIfAbsent(artist.getId(), id -> new HashSet<>());
            List<LocalDate> addedDates = added.computeIfAbsent(artist.getId(), id -> new ArrayList<>());
            if (draft.date() != null) {
                lineup.get(artist.getId()).add(draft.date());
                addedDates.add(draft.date());
            }
            return Row.added(draft.line().raw(), (listed ? "출연일 추가: " : "라인업 추가: ") + artist.getName()
                    + " · " + dateLabel(draft.date()));
        }

        boolean hasAny() {
            return !added.isEmpty();
        }

        List<Long> artistIds() {
            return List.copyOf(added.keySet());
        }

        Map<Long, List<LocalDate>> datesByArtistId() {
            return added;
        }
    }

    /**
     * 입력 한 번을 처리하는 동안의 상태. 등록되지 않은 아티스트의 줄이 있을 때만 후보를 읽는다(candidateBatch).
     */
    private final class Session {

        private final Festival festival;
        private final BulkInput input;
        private final LineupArtistResolver resolver;
        private final LineupChanges changes;
        private CandidateAppearanceBatch candidateBatch;

        Session(Festival festival, BulkInput input, LineupArtistResolver resolver, LineupChanges changes) {
            this.festival = festival;
            this.input = input;
            this.resolver = resolver;
            this.changes = changes;
        }

        LineupChanges changes() {
            return changes;
        }

        Row toRow(CsvLine line) {
            try {
                Draft draft = parse(line);
                return draft.isCandidate() ? recordCandidate(draft) : changes.add(draft);
            } catch (InvalidRequestException e) {
                return Row.failed(line.raw(), e.getMessage());
            }
        }

        // 아티스트 이름만 한 칸 적은 줄은 날짜 미정으로 본다
        private Draft parse(CsvLine line) {
            boolean nameOnly = line.fields().size() == 1;
            String dateText = nameOnly ? "" : line.field(0);
            String name = nameOnly ? line.field(0) : line.field(1);
            LocalDate date = dateText.isEmpty() ? null
                    : FestivalDateField.parse(dateText, festival.getStartDate(), festival.getEndDate());
            if (name.isEmpty() || (nameOnly && DATE_ONLY.matcher(name).matches())) {
                throw new InvalidRequestException("아티스트를 입력해주세요. 한 줄에 \"날짜, 아티스트\"로 적어주세요: "
                        + line.raw());
            }
            Optional<Artist> artist = resolver.resolve(name);
            if (artist.isEmpty() && !input.saveUnregisteredAsCandidates()) {
                throw new InvalidRequestException(ArtistCandidateService.unregisteredMessage(name));
            }
            return new Draft(line, date, name, artist.orElse(null));
        }

        private Row recordCandidate(Draft draft) {
            if (candidateBatch == null) {
                candidateBatch = artistCandidateService.startBatch(festival);
            }
            return candidateBatch.record(draft.name(), AppearanceFields.lineup(draft.date(), input.sourceUrl()))
                    .toRow(draft.line().raw(), dateLabel(draft.date()));
        }
    }
}
