package com.feple.feple_backend.artistcandidate.service;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.service.PerformanceKey;
import com.feple.feple_backend.timetable.service.TimetableService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 후보의 출연 기록을 정식 아티스트의 라인업·타임테이블로 옮긴다. 부르는 쪽의 트랜잭션 안에서 동작한다.
 * 이미 같은 공연이 있으면 그 기록만 건너뛰고 나머지는 옮긴다 — 예외를 던지면 트랜잭션 전체가 롤백되므로
 * 충돌은 저장하기 전에 미리 걸러낸다.
 */
@Component
@RequiredArgsConstructor
class CandidateAppearanceTransfer {

    static final String TIMETABLE_CONFLICT = "같은 날짜·시작 시간에 이미 등록된 공연이라 건너뜁니다.";
    static final String LINEUP_DUPLICATE = "이미 라인업에 있는 출연일이라 건너뜁니다.";
    static final String DELETED_FESTIVAL = "삭제된 페스티벌이라 옮기지 않습니다.";
    // TimetableService.getEntries의 캐시 (키: festivalId)
    private static final String TIMETABLE_CACHE = "timetable";

    private final FestivalRepository festivalRepository;
    private final ArtistFestivalService artistFestivalService;
    private final TimetableService timetableService;
    private final AdminReviewService adminReviewService;
    private final CacheManager cacheManager;

    /** 옮길 아티스트. 타임테이블은 이름으로 라인업과 연결되므로 아티스트 이름이 필요하다. */
    record Target(Long artistId, String artistName) {}

    /**
     * 이전 결과. rows는 기록마다 옮겼는지·건너뛰었는지, reviewFestivals는 라인업·타임테이블이 바뀌어
     * "검수 필요"로 표시한 페스티벌 이름이다(이미 "검수 완료"인 라인업은 그대로 둔다).
     */
    record Outcome(List<Row> rows, List<String> reviewFestivals) {}

    Outcome transfer(Target target, List<CandidateAppearance> appearances) {
        // 여러 페스티벌의 행을 잠그므로, 동시에 다른 이전이 돌아도 교착되지 않게 id 순서로 잠근다
        Map<Long, List<CandidateAppearance>> byFestival = appearances.stream()
                .collect(Collectors.groupingBy(CandidateAppearance::getFestivalId, TreeMap::new, Collectors.toList()));
        List<Row> rows = new ArrayList<>();
        List<String> reviewFestivals = new ArrayList<>();
        byFestival.forEach((festivalId, festivalAppearances) -> {
            FestivalTransfer result = transferToFestival(festivalId, target, festivalAppearances);
            rows.addAll(result.rows());
            if (result.changed()) {
                reviewFestivals.add(festivalAppearances.get(0).getFestivalTitle());
            }
        });
        evictTimetablesAfterCommit(byFestival.keySet());
        return new Outcome(rows, reviewFestivals);
    }

    // createEntry가 지우는 캐시는 트랜잭션이 끝나기 전에 지워져, 그사이 앱이 읽은 옛 타임테이블이 다시 캐시될 수
    // 있다(캐시가 트랜잭션을 모른다). 여러 페스티벌을 옮기는 동안 그럴 수 있으므로 커밋한 뒤 한 번 더 지운다.
    private void evictTimetablesAfterCommit(Set<Long> festivalIds) {
        Cache cache = cacheManager.getCache(TIMETABLE_CACHE);
        if (cache == null || festivalIds.isEmpty()) return;
        Set<Long> ids = Set.copyOf(festivalIds);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            ids.forEach(cache::evict);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                ids.forEach(cache::evict);
            }
        });
    }

    // 한 페스티벌의 이전 결과. changed는 라인업(아티스트·출연일)이나 타임테이블이 실제로 바뀌었는지다.
    private record FestivalTransfer(List<Row> rows, boolean changed) {}

    // 페스티벌 행을 잠가 일괄 입력과 동시에 돌아도 같은 공연이 두 번 들어가지 않게 한다(TimetableBulkWriter와 같은 잠금)
    private FestivalTransfer transferToFestival(Long festivalId, Target target, List<CandidateAppearance> appearances) {
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌");
        if (festival.isDeleted()) {
            return new FestivalTransfer(appearances.stream()
                    .map(appearance -> Row.skipped(describe(appearance), DELETED_FESTIVAL)).toList(), false);
        }
        LineupState lineup = currentLineup(festivalId, target.artistId());
        Set<PerformanceKey> performances = timetableService.getPerformanceKeys(festivalId);
        List<LocalDate> dates = appearances.stream().map(CandidateAppearance::getPerformanceDate)
                .filter(Objects::nonNull).distinct().toList();
        // 기록을 모두 건너뛰어도 아래 link가 아티스트·출연일을 라인업에 더할 수 있으므로 미리 판단해 둔다
        boolean lineupChanged = !lineup.listed() || !lineup.dates().containsAll(dates);
        // 라인업에 먼저 넣어야 공연을 저장할 때 출연일·스테이지가 라인업에 함께 등록된다
        artistFestivalService.linkArtistsWithoutNotification(festivalId, List.of(target.artistId()),
                Map.of(target.artistId(), dates));
        List<Row> rows = appearances.stream()
                .map(appearance -> appearance.hasTime()
                        ? toTimetable(festival, target, appearance, performances)
                        : toLineup(appearance, lineup))
                .toList();
        // 라인업이나 타임테이블이 바뀌었을 때만 검수 필요로 표시한다
        boolean changed = lineupChanged || rows.stream().anyMatch(row -> row.status() == Status.ADDED);
        if (changed) {
            adminReviewService.markNeedsReview(AdminReviewTarget.LINEUP, festivalId, firstSourceUrl(appearances));
        }
        return new FestivalTransfer(rows, changed);
    }

    // 옮기기 전 라인업 상태. dates는 이번 이전에서 더한 날짜도 담아 같은 날짜를 두 번 "추가"로 보이지 않게 한다.
    private record LineupState(boolean listed, Set<LocalDate> dates) {}

    private LineupState currentLineup(Long festivalId, Long artistId) {
        List<ArtistFestivalResponseDto> own = artistFestivalService.getArtistFestivals(festivalId).stream()
                .filter(lineup -> artistId.equals(lineup.getArtistId())).toList();
        Set<LocalDate> dates = own.stream().map(ArtistFestivalResponseDto::getPerformanceDates)
                .filter(Objects::nonNull).flatMap(List::stream).map(LocalDate::parse)
                .collect(Collectors.toCollection(HashSet::new));
        return new LineupState(!own.isEmpty(), dates);
    }

    private Row toTimetable(Festival festival, Target target, CandidateAppearance appearance,
                            Set<PerformanceKey> performances) {
        PerformanceKey key = PerformanceKey.of(appearance.getPerformanceDate(), target.artistName(),
                appearance.getStartTime());
        if (!performances.add(key)) {
            return Row.skipped(describe(appearance), TIMETABLE_CONFLICT);
        }
        timetableService.createEntry(festival, toRequest(target, appearance));
        return Row.added(describe(appearance), "라인업·타임테이블에 추가했습니다.");
    }

    // 날짜 미정 기록은 라인업에만 남는다. 이미 라인업에 있던 아티스트의 날짜 미정 기록은 더할 것이 없다.
    private static Row toLineup(CandidateAppearance appearance, LineupState lineup) {
        LocalDate date = appearance.getPerformanceDate();
        boolean alreadyListed = date == null ? lineup.listed() : !lineup.dates().add(date);
        return alreadyListed ? Row.skipped(describe(appearance), LINEUP_DUPLICATE)
                : Row.added(describe(appearance), "라인업에 추가했습니다.");
    }

    // 추정한 종료 시간은 비워서 넘겨 다시 추정되게 한다 — 그래야 타임테이블에도 "종료 추정"으로 표시된다
    private static TimetableEntryRequestDto toRequest(Target target, CandidateAppearance appearance) {
        TimetableEntryRequestDto request = new TimetableEntryRequestDto();
        request.setArtistName(target.artistName());
        request.setFestivalDate(appearance.getPerformanceDate());
        request.setStageName(appearance.getStageName());
        request.setStartTime(appearance.getStartTime());
        request.setEndTime(appearance.isEndTimeEstimated() ? null : appearance.getEndTime());
        return request;
    }

    private static String firstSourceUrl(List<CandidateAppearance> appearances) {
        return appearances.stream().map(CandidateAppearance::getSourceUrl)
                .filter(url -> url != null && !url.isBlank()).findFirst().orElse(null);
    }

    /** 결과 표의 "입력" 칸 — 어느 페스티벌의 어떤 기록인지 */
    static String describe(CandidateAppearance appearance) {
        StringBuilder text = new StringBuilder(appearance.getFestivalTitle()).append(" · ")
                .append(appearance.getPerformanceDate() != null ? appearance.getPerformanceDate() : "날짜 미정");
        if (appearance.getStartTime() != null) {
            text.append(' ').append(appearance.getStartTime());
            if (appearance.getEndTime() != null) text.append(" ~ ").append(appearance.getEndTime());
        }
        if (appearance.getStageName() != null) text.append(" · ").append(appearance.getStageName());
        return text.toString();
    }
}
