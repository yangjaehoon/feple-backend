package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistfestival.entity.LineupUpdate;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.FestivalDateField;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.service.StageService;
import com.feple.feple_backend.timetable.dto.EstimatedEndEntry;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.dto.TimetableEntryResponseDto;
import com.feple.feple_backend.timetable.dto.TimetableInputBatch;
import com.feple.feple_backend.timetable.entity.PerformanceTime;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.entity.TimetableEntryFields;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TimetableService {

    private final TimetableRepository timetableRepository;
    private final FestivalRepository festivalRepository;
    private final StageService stageService;
    private final ArtistFestivalService artistFestivalService;
    private final ArtistRepository artistRepository;
    private final TimetableEntryBatchPersister entryBatchPersister;

    @Transactional(readOnly = true)
    @Cacheable(value = "timetable", key = "#festivalId")
    public List<TimetableEntryResponseDto> getEntries(Long festivalId) {
        return timetableRepository.findByFestivalIdWithStage(festivalId)
                .stream()
                .map(TimetableEntryResponseDto::from)
                .sorted(Comparator
                        .comparing(TimetableEntryResponseDto::getFestivalDate)
                        .thenComparingInt(TimetableEntryResponseDto::getStageOrder)
                        .thenComparing(TimetableEntryResponseDto::getStartTime))
                .toList();
    }

    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public TimetableEntryResponseDto createEntry(Long festivalId, TimetableEntryRequestDto req) {
        Festival festival = getFestivalOrThrow(festivalId);
        // 관리자 화면 한 건 추가 — 날짜 칸이 기간으로 제한돼 있지만 자동화 도구는 넘을 수 있어 서버에서도 막는다
        requireWithinFestivalPeriod(festival, req.getFestivalDate());
        return createEntry(festival, req);
    }

    // OCR 일괄 적용처럼 같은 festivalId로 여러 엔트리를 연속 생성하는 호출부가 매 엔트리마다
    // festival을 재조회하지 않도록, 호출부가 한 번만 조회한 Festival을 재사용할 수 있게 공개한다.
    @Transactional
    @CacheEvict(value = "timetable", key = "#festival.id")
    public TimetableEntryResponseDto createEntry(Festival festival, TimetableEntryRequestDto req) {
        return createEntry(festival, req, null);
    }

    /** inputBatchAt: "한 번에 입력"으로 저장할 때 그 입력 건의 시각(직접 추가면 null). */
    @Transactional
    @CacheEvict(value = "timetable", key = "#festival.id")
    public TimetableEntryResponseDto createEntry(Festival festival, TimetableEntryRequestDto req,
                                                 LocalDateTime inputBatchAt) {
        Long festivalId = festival.getId();
        PerformanceTime time = resolveTime(req);
        StageResolution stageResolution = resolveStage(festivalId, req.getStageName());

        String color = (req.getColor() != null && !req.getColor().isBlank()) ? req.getColor().trim() : null;
        TimetableEntry entry = TimetableEntry.builder()
                .festival(festival)
                .stage(stageResolution.stage())
                .stageName(stageResolution.stageName())
                .artistName(req.getArtistName() != null ? req.getArtistName().trim() : "")
                .festivalDate(req.getFestivalDate())
                .startTime(time.start())
                .endTime(time.end())
                .endTimeEstimated(time.estimated())
                .color(color)
                .inputBatchAt(inputBatchAt)
                .build();
        TimetableEntry saved = timetableRepository.save(entry);
        syncMembers(saved, req.getMemberArtistIds());
        broadcastLineupUpdate(festivalId, saved);
        return TimetableEntryResponseDto.from(saved);
    }

    /** 이 페스티벌에 이미 등록된 공연들. 일괄 입력·후보 이전이 같은 공연을 두 번 넣지 않게 확인한다. */
    @Transactional(readOnly = true)
    public Set<PerformanceKey> getPerformanceKeys(Long festivalId) {
        return PerformanceKey.of(timetableRepository.findByFestivalIdWithStage(festivalId));
    }

    // 일괄 입력(FestivalDateField.parse)과 같은 규칙. 날짜가 비었으면 DTO 검증(@NotNull)에 맡긴다
    private static void requireWithinFestivalPeriod(Festival festival, LocalDate date) {
        if (date == null) return;
        FestivalDateField.requireWithinPeriod(date, festival.getStartDate(), festival.getEndDate(), date.toString());
    }

    public Festival getFestivalOrThrow(Long festivalId) {
        return EntityLoader.getOrThrow(festivalRepository::findById, festivalId, "페스티벌");
    }

    public record BatchCreateResult(TimetableEntry entry, RuntimeException error) {}

    // createEntry(Festival, req)의 배치 버전 — OCR 일괄 적용(60~100건)이 항목마다 스테이지 조회
    // (resolveStage)와 라인업 역동기화(syncFromTimetableEntry) 쿼리를 반복하지 않도록, festival의
    // 스테이지 목록을 한 번만 조회해 맵으로 매칭하고 라인업 동기화도 전부 모았다가 한 번에 처리한다.
    // 항목별 실패는 예외를 던지지 않고 결과에 담아, 앞선 성공 건이 뒤 항목의 실패로 롤백되지 않게 한다.
    @Transactional
    @CacheEvict(value = "timetable", key = "#festival.id")
    public List<BatchCreateResult> createEntriesBatch(Festival festival, List<TimetableEntryRequestDto> reqs) {
        Long festivalId = festival.getId();
        Map<String, Stage> stagesByName = stageService.getStages(festivalId).stream()
                .collect(Collectors.toMap(Stage::getName, s -> s, (a, b) -> a));

        List<BatchCreateResult> results = new ArrayList<>();
        List<ArtistFestivalService.ArtistNameLineup> lineupUpdates = new ArrayList<>();
        for (TimetableEntryRequestDto req : reqs) {
            try {
                resolveTime(req); // 시간이 잘못된 항목은 저장을 시도하지 않는다
                String stageName = (req.getStageName() == null || req.getStageName().isBlank())
                        ? "" : req.getStageName().trim();
                Stage stage = stageName.isEmpty() ? null : stagesByName.get(stageName);
                // 항목마다 독립 트랜잭션으로 저장 — 하나가 DB 제약 위반 등으로 실패해도
                // 영속성 컨텍스트 오염이 다른 항목에 전파되지 않는다 (자세한 이유는
                // TimetableEntryBatchPersister 클래스 주석 참고)
                TimetableEntry saved = entryBatchPersister.saveIsolated(festival, stage, stageName, req);

                LineupUpdate lineup = new LineupUpdate(saved.getStageName(), saved.getFestivalDate());
                saved.getPerformerNames().forEach(performer ->
                        lineupUpdates.add(new ArtistFestivalService.ArtistNameLineup(performer, lineup)));
                results.add(new BatchCreateResult(saved, null));
            } catch (RuntimeException e) {
                results.add(new BatchCreateResult(null, e));
            }
        }
        artistFestivalService.syncFromTimetableEntriesBatch(festivalId, lineupUpdates);
        return results;
    }

    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public void updateEntry(Long festivalId, Long entryId, TimetableEntryRequestDto req) {
        TimetableEntry entry = EntityLoader.getOrThrow(timetableRepository::findById, entryId, "타임테이블 항목");
        EntityLoader.requireBelongsToFestival(festivalId, entry.getFestivalId(), "항목이");
        requireWithinFestivalPeriod(entry.getFestival(), req.getFestivalDate());
        PerformanceTime time = resolveTime(req);
        StageResolution stageResolution = resolveStage(festivalId, req.getStageName());
        LocalDate previousDate = entry.getFestivalDate();
        Set<String> previousPerformers = findPerformersOnlyIn(entry);
        entry.update(new TimetableEntryFields(
                req.getArtistName() != null ? req.getArtistName().trim() : "",
                stageResolution.stageName(),
                stageResolution.stage(),
                req.getFestivalDate(),
                time,
                req.getColor()));
        syncMembers(entry, req.getMemberArtistIds());
        LocalDate movedFrom = previousDate.equals(entry.getFestivalDate()) ? null : previousDate;
        Set<String> performers = entry.getPerformerNames();
        for (String performer : performers) {
            artistFestivalService.syncFromTimetableEntry(festivalId, performer, new LineupUpdate(
                    entry.getStageName(), entry.getFestivalDate(),
                    previousPerformers.contains(performer) ? movedFrom : null));
        }
        // 이 공연에서 빠진 출연자
        previousPerformers.removeAll(performers);
        unregisterPerformers(festivalId, previousPerformers, previousDate);
    }

    // 이 항목의 출연자 중 같은 날짜에 다른 공연이 없는 사람 — 항목을 옮기거나 지우면 원래 날짜에는
    // 더 이상 출연하지 않으므로 출연일도 함께 정리해야 한다.
    private Set<String> findPerformersOnlyIn(TimetableEntry entry) {
        Set<String> performers = entry.getPerformerNames();
        timetableRepository.findByFestivalIdWithStage(entry.getFestivalId()).stream()
                .filter(other -> !other.getId().equals(entry.getId()))
                .filter(other -> other.getFestivalDate().equals(entry.getFestivalDate()))
                .forEach(other -> performers.removeAll(other.getPerformerNames()));
        return performers;
    }

    private void unregisterPerformers(Long festivalId, Set<String> performers, LocalDate date) {
        performers.forEach(performer -> artistFestivalService.unregisterTimetableDay(festivalId, performer, date));
    }

    private record StageResolution(String stageName, Stage stage) {}

    private StageResolution resolveStage(Long festivalId, String rawStageName) {
        String stageName = (rawStageName == null || rawStageName.isBlank()) ? "" : rawStageName.trim();
        Stage stage = stageName.isEmpty() ? null : stageService.findByFestivalIdAndName(festivalId, stageName).orElse(null);
        // stage FK로 매칭되면 무대명은 stage.name이 단일 출처 — 문자열 사본을 남기지 않는다.
        return new StageResolution(stage != null ? null : stageName, stage);
    }

    private static PerformanceTime resolveTime(TimetableEntryRequestDto req) {
        return PerformanceTime.of(req.getStartTime(), req.getEndTime());
    }

    private void broadcastLineupUpdate(Long festivalId, TimetableEntry entry) {
        LineupUpdate lineup = new LineupUpdate(entry.getStageName(), entry.getFestivalDate());
        entry.getPerformerNames().forEach(performer ->
                artistFestivalService.syncFromTimetableEntry(festivalId, performer, lineup));
    }

    private void syncMembers(TimetableEntry entry, List<Long> memberArtistIds) {
        TimetableMemberSync.sync(artistRepository, entry, memberArtistIds);
    }

    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public void deleteEntry(Long festivalId, Long entryId) {
        TimetableEntry entry = EntityLoader.getOrThrow(timetableRepository::findById, entryId, "타임테이블 항목");
        EntityLoader.requireBelongsToFestival(festivalId, entry.getFestivalId(), "항목이");
        Set<String> performers = findPerformersOnlyIn(entry);
        timetableRepository.delete(entry);
        unregisterPerformers(festivalId, performers, entry.getFestivalDate());
    }

    /** 고른 공연을 한꺼번에 지운다. 이 페스티벌의 공연이 아닌 id는 건너뛴다. 지운 공연 수를 돌려준다. */
    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public int deleteEntries(Long festivalId, Collection<Long> entryIds) {
        Set<Long> ids = entryIds == null ? Set.of()
                : entryIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) return 0;
        return deleteMatching(festivalId, entry -> ids.contains(entry.getId()));
    }

    /** "한 번에 입력" 한 건으로 저장한 공연을 모두 지운다. 지운 공연 수를 돌려준다. */
    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public int deleteInputBatch(Long festivalId, LocalDateTime inputAt) {
        return deleteMatching(festivalId, entry -> inputAt.equals(entry.getInputBatchAt()));
    }

    @Transactional(readOnly = true)
    public List<TimetableInputBatch> getInputBatches(Long festivalId) {
        return timetableRepository.findInputBatches(festivalId);
    }

    @Transactional(readOnly = true)
    public List<EstimatedEndEntry> getEstimatedEntries() {
        return timetableRepository.findEstimatedOnLiveFestivals(TimetableEntry.ANNOUNCEMENT_SENTINEL).stream()
                .map(entry -> new EstimatedEndEntry(entry.getFestivalId(), entry.getFestival().getTitle(),
                        entry.getFestival().getEndDate(), entry.getFestivalDate(), entry.getStageName(),
                        entry.getArtistName(), entry.getStartTime(), entry.getEndTime()))
                .toList();
    }

    // 지운 공연의 출연자 중 같은 날 남은 공연이 없는 사람은 그날 출연일도 정리한다(deleteEntry와 같은 규칙).
    // 페스티벌의 공연을 한 번만 읽어 남는 공연과 지울 공연을 메모리에서 나눈다.
    private int deleteMatching(Long festivalId, Predicate<TimetableEntry> condition) {
        Map<Boolean, List<TimetableEntry>> split = timetableRepository.findByFestivalIdWithStage(festivalId).stream()
                .collect(Collectors.partitioningBy(condition));
        List<TimetableEntry> targets = split.get(true);
        if (targets.isEmpty()) return 0;
        Map<LocalDate, Set<String>> remaining = performersByDate(split.get(false));
        Map<LocalDate, Set<String>> removed = performersByDate(targets);
        timetableRepository.deleteAll(targets);
        removed.forEach((date, performers) -> {
            performers.removeAll(remaining.getOrDefault(date, Set.of()));
            unregisterPerformers(festivalId, performers, date);
        });
        return targets.size();
    }

    private static Map<LocalDate, Set<String>> performersByDate(List<TimetableEntry> entries) {
        Map<LocalDate, Set<String>> byDate = new HashMap<>();
        entries.forEach(entry -> byDate.computeIfAbsent(entry.getFestivalDate(), date -> new HashSet<>())
                .addAll(entry.getPerformerNames()));
        return byDate;
    }
}
