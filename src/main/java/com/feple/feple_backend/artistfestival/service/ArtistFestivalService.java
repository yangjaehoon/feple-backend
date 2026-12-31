package com.feple.feple_backend.artistfestival.service;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.repository.ArtistFestivalSongRepository;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalCreateRequestDto;
import com.feple.feple_backend.artistfestival.dto.ArtistFestivalResponseDto;
import com.feple.feple_backend.artistfestival.dto.ArtistNameOption;
import com.feple.feple_backend.artistfestival.dto.PerformanceDayDto;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.entity.ArtistFestivalDay;
import com.feple.feple_backend.artistfestival.entity.LineupUpdate;
import com.feple.feple_backend.artistfestival.event.ArtistAddedToFestivalEvent;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.KoreaClock;
import com.feple.feple_backend.global.exception.ConflictException;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import com.feple.feple_backend.timetable.service.LineupDayChange;
import com.feple.feple_backend.timetable.service.TimetableSyncService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistFestivalService {

    private final KoreaClock koreaClock;
    private final ArtistFestivalRepository artistFestivalRepository;
    private final ArtistFestivalSongRepository artistFestivalSongRepository;

    static final String SETLIST_REMAINS_MESSAGE =
            "셋리스트가 등록된 아티스트는 라인업에서 제외할 수 없습니다. 셋리스트를 먼저 삭제해주세요.";
    static final String TRASHED_ARTIST_MESSAGE = "휴지통에 있는 아티스트는 라인업에 추가할 수 없습니다.";
    private final FestivalRepository festivalRepository;
    private final ArtistRepository artistRepository;
    private final FileStorageService fileStorageService;
    private final TimetableRepository timetableRepository;
    private final TimetableSyncService timetableSyncService;
    private final ApplicationEventPublisher eventPublisher;

    // 앱의 참여 아티스트 목록과 관리자 라인업 그리드가 함께 쓴다. 그리드 저장(updateArtistFestivalsBatch)이
    // 같은 effectiveDays를 "수정 전 상태"로 비교하므로, 화면에 보인 값과 비교 기준이 어긋나지 않는다.
    public List<ArtistFestivalResponseDto> getArtistFestivals(Long festivalId) {
        TimetableDays timetableDays = loadTimetableDays(festivalId);
        return artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(festivalId).stream()
                .map(af -> toResponse(af, timetableDays.of(af.getArtistName())))
                .toList();
    }

    // 타임테이블을 한 번만 조회해 출연자별 공연 날짜를 만든다 (N+1 방지). 출연자는 대표 아티스트와
    // 크루 멤버 모두다 — 타임테이블 완료 판정(computeTimetableCompleteMap)과 같은 기준이어야
    // 멤버의 출연일을 그리드에서 바꿨을 때 타임테이블과 어긋나는 것을 막을 수 있다.
    private TimetableDays loadTimetableDays(Long festivalId) {
        Map<String, Map<LocalDate, String>> daysByPerformer = new HashMap<>();
        Map<String, Set<LocalDate>> leadDates = new HashMap<>();
        for (TimetableEntry entry : timetableRepository.findByFestivalIdWithStage(festivalId)) {
            String stage = normalizeStage(entry.getStageName());
            // getPerformerNames는 공지 항목이면 비어 있다. putIfAbsent는 값이 null인 키를 채워 주므로,
            // 스테이지가 있는 첫 항목의 이름이 남는다
            entry.getPerformerNames().forEach(performer -> daysByPerformer
                    .computeIfAbsent(performer, name -> new TreeMap<>())
                    .putIfAbsent(entry.getFestivalDate(), stage));
            if (!entry.getPerformerNames().isEmpty()) {
                leadDates.computeIfAbsent(entry.getArtistName(), name -> new HashSet<>()).add(entry.getFestivalDate());
            }
        }
        return new TimetableDays(daysByPerformer, leadDates);
    }

    /**
     * 출연자 → (날짜 → 그날 첫 스테이지명, 스테이지가 없으면 null)과, 대표 아티스트로 나오는 날짜.
     * 크루 멤버로만 나오는 날짜는 라인업에서 옮길 수 없다 — 타임테이블 동기화(syncDays)는 대표 아티스트의
     * 공연만 옮기고, 멤버 한 명 때문에 크루 공연 전체를 옮겨서도 안 된다.
     */
    private record TimetableDays(Map<String, Map<LocalDate, String>> byPerformer, Map<String, Set<LocalDate>> leadDates) {

        Map<LocalDate, String> of(String performer) {
            return byPerformer.getOrDefault(performer, Map.of());
        }

        Set<LocalDate> crewOnlyDates(String performer) {
            Set<LocalDate> dates = new HashSet<>(of(performer).keySet());
            dates.removeAll(leadDates.getOrDefault(performer, Set.of()));
            return dates;
        }
    }

    // 등록된 출연일과 타임테이블 날짜를 합친, 화면에 보이는 출연일(날짜 → 스테이지).
    // 출연일에 스테이지가 없으면 타임테이블의 스테이지를 보여준다.
    private static SortedMap<LocalDate, String> effectiveDays(ArtistFestival af, Map<LocalDate, String> timetableDays) {
        SortedMap<LocalDate, String> days = new TreeMap<>(timetableDays);
        for (ArtistFestivalDay day : af.getDays()) {
            if (day.getStageName() != null || !days.containsKey(day.getPerformanceDate())) {
                days.put(day.getPerformanceDate(), day.getStageName());
            }
        }
        return days;
    }

    private static String normalizeStage(String stageName) {
        return (stageName != null && !stageName.isBlank()) ? stageName : null;
    }

    @Transactional
    public Long addArtistToFestival(Long festivalId, ArtistFestivalCreateRequestDto request) {
        Festival festival = loadFestivalForLineupAdd(festivalId);
        Artist artist = EntityLoader.getOrThrow(artistRepository::findById, request.getArtistId(), "아티스트");
        if (artist.isDeleted()) {
            throw new InvalidRequestException(TRASHED_ARTIST_MESSAGE);
        }

        if (artistFestivalRepository.existsByFestivalIdAndArtistId(festivalId, request.getArtistId())) {
            throw new ConflictException("이미 이 페스티벌에 참여 중인 아티스트입니다.");
        }

        ArtistFestival artistFestival = ArtistFestival.builder()
                .festival(festival)
                .artist(artist)
                .lineupOrder(request.getLineupOrder())
                .stageName(request.getStageName())
                .build();

        ArtistFestival saved = artistFestivalRepository.save(artistFestival);

        // 트랜잭션 커밋 후에만 알림 발송 — 아직 시작 전인 페스티벌에만 발송
        if (isBeforeFestivalStart(festival)) {
            publishArtistAddedEvent(artist, festival);
        }

        return saved.getId();
    }

    // 페스티벌/아티스트/기존 참여 여부를 아티스트 수만큼 반복 조회하지 않고 한 번씩만 조회한다
    // (OCR 라인업 일괄 등록·관리자 페이지 아티스트 일괄 추가에서 공통으로 사용).
    @Transactional
    public LinkArtistsResult linkArtistsToFestival(Long festivalId, List<Long> artistIds) {
        return linkArtistsToFestival(festivalId, artistIds, Map.of());
    }

    // 라인업 OCR처럼 아티스트별 출연일을 함께 등록해야 하는 경우 사용 (performanceDatesByArtistId에
    // 없는 아티스트는 날짜 없이 등록되며, 이후 타임테이블 등록 시 자동으로 보충된다).
    // 이미 참여 중인 아티스트는 새로 등록하지 않되, 아직 없는 출연일만 추가한다 —
    // DAY1/DAY2 포스터를 따로 올려도 두 날짜가 모두 남는다.
    @Transactional
    public LinkArtistsResult linkArtistsToFestival(Long festivalId, List<Long> artistIds,
                                                     Map<Long, List<LocalDate>> performanceDatesByArtistId) {
        return link(festivalId, artistIds, performanceDatesByArtistId, true);
    }

    // 후보 아티스트의 출연 기록을 옮길 때 쓴다. 이미 지난 입력을 옮기는 것이라 시작 전 페스티벌이어도
    // 팔로워에게 "라인업 추가" 알림을 보내지 않는다.
    @Transactional
    public LinkArtistsResult linkArtistsWithoutNotification(Long festivalId, List<Long> artistIds,
                                                             Map<Long, List<LocalDate>> performanceDatesByArtistId) {
        return link(festivalId, artistIds, performanceDatesByArtistId, false);
    }

    private LinkArtistsResult link(Long festivalId, List<Long> artistIds,
                                   Map<Long, List<LocalDate>> performanceDatesByArtistId, boolean notifyFollowers) {
        if (artistIds == null || artistIds.isEmpty()) return new LinkArtistsResult(0, 0, 0);

        Festival festival = loadFestivalForLineupAdd(festivalId);
        Map<Long, ArtistFestival> existingByArtistId = artistFestivalRepository
                .findByFestivalIdOrderByLineupOrderAsc(festivalId).stream()
                .collect(Collectors.toMap(ArtistFestival::getArtistId, af -> af));
        Map<Long, Artist> artistsById = artistRepository.findAllById(artistIds).stream()
                .collect(Collectors.toMap(Artist::getId, a -> a));

        ArtistLinkBatch batch = classifyArtistsToLink(artistIds,
                new ArtistLinkContext(artistsById, existingByArtistId, festival, performanceDatesByArtistId));
        artistFestivalRepository.saveAll(batch.toSave());

        // 트랜잭션 커밋 후에만 알림 발송 — 아직 시작 전인 페스티벌에만 발송
        if (notifyFollowers && isBeforeFestivalStart(festival)) {
            batch.addedArtists().forEach(artist -> publishArtistAddedEvent(artist, festival));
        }
        return new LinkArtistsResult(batch.addedArtists().size(), batch.duplicates(), batch.errors());
    }

    // 휴지통 페스티벌은 상세 화면이 404라, 라인업을 추가하면 팔로워가 열 수 없는 페스티벌 알림을 받는다
    private Festival loadFestivalForLineupAdd(Long festivalId) {
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findById, festivalId, "페스티벌");
        if (festival.isDeleted()) {
            throw new InvalidRequestException("휴지통에 있는 페스티벌에는 라인업을 추가할 수 없습니다.");
        }
        return festival;
    }

    private record ArtistLinkBatch(List<ArtistFestival> toSave, List<Artist> addedArtists,
                                    int duplicates, int errors) {}

    // classifyArtistsToLink가 파라미터 4개 이상을 받지 않도록 묶은 배치 처리 컨텍스트
    private record ArtistLinkContext(Map<Long, Artist> artistsById, Map<Long, ArtistFestival> existingByArtistId,
                                      Festival festival, Map<Long, List<LocalDate>> performanceDatesByArtistId) {}

    private ArtistLinkBatch classifyArtistsToLink(List<Long> artistIds, ArtistLinkContext context) {
        int duplicates = 0, errors = 0;
        List<ArtistFestival> toSave = new ArrayList<>();
        List<Artist> addedArtists = new ArrayList<>();
        for (Long artistId : artistIds) {
            Artist artist = context.artistsById().get(artistId);
            // 휴지통 아티스트는 공개 라인업에서 빠지므로 추가해도 보이지 않고, 팔로워 알림만 나간다
            if (artist == null || artist.isDeleted()) {
                log.debug("[ArtistFestival] 존재하지 않는 아티스트라 건너뜀 festivalId={}, artistId={}",
                        context.festival().getId(), artistId);
                errors++;
                continue;
            }
            List<LocalDate> dates = context.performanceDatesByArtistId().getOrDefault(artistId, List.of());
            ArtistFestival existing = context.existingByArtistId().get(artistId);
            if (existing != null) {
                existing.addMissingDays(dates);
                duplicates++;
                continue;
            }
            ArtistFestival artistFestival = ArtistFestival.builder().festival(context.festival()).artist(artist).build();
            artistFestival.addMissingDays(dates);
            context.existingByArtistId().put(artistId, artistFestival);
            toSave.add(artistFestival);
            addedArtists.add(artist);
        }
        return new ArtistLinkBatch(toSave, addedArtists, duplicates, errors);
    }

    public record LinkArtistsResult(int added, int duplicates, int errors) {}

    private boolean isBeforeFestivalStart(Festival festival) {
        return festival.getStartDate() != null
                && festival.getStartDate().isAfter(koreaClock.today());
    }

    private void publishArtistAddedEvent(Artist artist, Festival festival) {
        eventPublisher.publishEvent(new ArtistAddedToFestivalEvent(
                artist.getId(), artist.getName(), artist.getNameEn(),
                festival.getId(), festival.getTitle(), festival.getTitleEn()));
    }

    // updateArtistFestivalsBatch/removeArtistFromFestival 공통 —
    // 다른 페스티벌 소속 참여 정보에 접근/수정하는 것을 막는다.
    private static boolean belongsToFestival(ArtistFestival af, Long festivalId) {
        return af.getFestivalId().equals(festivalId);
    }

    private static void assertBelongsToFestival(ArtistFestival af, Long festivalId) {
        if (!belongsToFestival(af, festivalId)) {
            throw new InvalidRequestException("잘못된 페스티벌입니다.");
        }
    }

    // 라인업 그리드 일괄 수정 — 행마다 조회를 반복하지 않고 참여 정보와 타임테이블을 한 번씩만 조회한다.
    // updates의 값은 그 아티스트의 출연일 전체이며, 목록에 없는 기존 출연일은 삭제된다.
    @Transactional
    public BatchUpdateResult updateArtistFestivalsBatch(Long festivalId, Map<Long, List<LineupUpdate>> updates) {
        if (updates.isEmpty()) return new BatchUpdateResult(0, 0);

        Map<Long, ArtistFestival> byId = artistFestivalRepository.findAllById(updates.keySet()).stream()
                .collect(Collectors.toMap(ArtistFestival::getId, af -> af));
        TimetableDays timetableDays = loadTimetableDays(festivalId);

        int success = 0, errors = 0;
        for (Map.Entry<Long, List<LineupUpdate>> entry : updates.entrySet()) {
            ArtistFestival af = byId.get(entry.getKey());
            if (af == null || !belongsToFestival(af, festivalId)) {
                errors++;
                continue;
            }
            LineupEdit edit = new LineupEdit(af, entry.getValue(),
                    timetableDays.of(af.getArtistName()), timetableDays.crewOnlyDates(af.getArtistName()));
            // 건너뛸 아티스트는 아무것도 건드리기 전에 걸러낸다. 적용 단계까지 들어가면
            // syncDays(별도 빈의 @Transactional)가 미등록 스테이지명에 예외를 던지고, 그 시점에
            // 트랜잭션이 rollback-only로 마킹돼 catch로 삼켜도 성공한 행까지 전부 롤백된다.
            // (OCR 타임테이블은 Stage 행 없이 자유문자열 무대명을 남기므로 실제로 도달하는 경로다)
            if (edit.hasDuplicateDates() || edit.dropsTimetabledDate() || edit.movesCrewOnlyDate()
                    || !hasOnlySyncableStages(festivalId, edit)) {
                log.warn("라인업 수정 건너뜀 — 날짜 중복, 타임테이블이 있는 날짜 삭제, 크루 공연 날짜 변경 또는 미등록 스테이지: "
                        + "festivalId={}, afId={}", festivalId, entry.getKey());
                errors++;
                continue;
            }
            applyLineupEdit(festivalId, edit);
            success++;
        }
        return new BatchUpdateResult(success, errors);
    }

    // 한 아티스트의 라인업 수정 요청과 비교 기준(수정 전 출연일)
    private record LineupEdit(ArtistFestival artistFestival, List<LineupUpdate> lineups,
                               Map<LocalDate, String> timetableDays, Set<LocalDate> crewOnlyDates) {

        List<LineupUpdate> dated() {
            return lineups.stream().filter(lineup -> lineup.date() != null).toList();
        }

        boolean hasDuplicateDates() {
            return dated().stream().map(LineupUpdate::date).distinct().count() != dated().size();
        }

        // 타임테이블이 남아 있는 날짜는 지워도 타임테이블 때문에 다시 나타나므로, 조용히 무시하지 않고 거부한다.
        boolean dropsTimetabledDate() {
            Set<LocalDate> keptDates = dated().stream().map(LineupUpdate::previousDate)
                    .filter(Objects::nonNull).collect(Collectors.toSet());
            return !keptDates.containsAll(timetableDays.keySet());
        }

        // 크루 멤버로만 나오는 날짜의 날짜·스테이지를 바꾸면 타임테이블은 그대로라 서로 어긋난다
        boolean movesCrewOnlyDate() {
            return timetableChanges().stream().anyMatch(change -> crewOnlyDates.contains(change.previousDate()));
        }

        String previousStage(LineupUpdate lineup) {
            return lineup.previousDate() != null
                    ? effectiveDays(artistFestival, timetableDays).get(lineup.previousDate())
                    : artistFestival.getStageName();
        }

        // 새로 추가한 날짜는 옮길 타임테이블 항목이 없으므로, 기존 날짜를 수정한 행만 추린다.
        List<LineupDayChange> timetableChanges() {
            return dated().stream()
                    .filter(lineup -> lineup.previousDate() != null)
                    .map(lineup -> new LineupDayChange(lineup.previousDate(), lineup.date(),
                            Objects.equals(lineup.stageName(), previousStage(lineup)) ? null : lineup.stageName()))
                    .filter(change -> change.newStage() != null || !change.newDate().equals(change.previousDate()))
                    .toList();
        }
    }

    private boolean hasOnlySyncableStages(Long festivalId, LineupEdit edit) {
        return edit.lineups().stream().allMatch(lineup ->
                timetableSyncService.canSyncStage(festivalId, lineup.stageName(), edit.previousStage(lineup)));
    }

    // 출연일 교체 + 타임테이블 역방향 동기화. 변경분은 엔티티를 바꾸기 전 상태와 비교해 먼저 계산한다.
    private void applyLineupEdit(Long festivalId, LineupEdit edit) {
        List<LineupDayChange> changes = edit.timetableChanges();
        edit.artistFestival().replaceDays(edit.lineups());
        if (!changes.isEmpty()) {
            timetableSyncService.syncDays(festivalId, edit.artistFestival().getArtistName(), changes);
        }
    }

    public record BatchUpdateResult(int success, int errors) {}

    // 타임테이블 항목 저장 후 ArtistFestival 날짜·스테이지 역방향 동기화
    @Transactional
    public void syncFromTimetableEntry(Long festivalId, String artistName, LineupUpdate lineup) {
        if (artistName == null || artistName.isBlank()) return;
        artistFestivalRepository.findByFestivalIdAndArtistName(festivalId, artistName)
                .ifPresent(af -> af.registerDay(lineup));
    }

    // 타임테이블 항목이 지워지거나 옮겨져 그 날짜에 공연이 없어졌을 때, 자동 등록됐던 출연일을 정리한다
    @Transactional
    public void unregisterTimetableDay(Long festivalId, String artistName, LocalDate date) {
        if (artistName == null || artistName.isBlank()) return;
        artistFestivalRepository.findByFestivalIdAndArtistName(festivalId, artistName)
                .ifPresent(af -> af.unregisterTimetableDay(date));
    }

    public record ArtistNameLineup(String artistName, LineupUpdate lineup) {}

    // syncFromTimetableEntry의 배치 버전 — OCR 타임테이블 일괄 적용(60~100건) 시 항목마다
    // artistName으로 ArtistFestival을 조회하지 않도록, festival 전체를 한 번만 조회해 메모리에서
    // 매칭한다.
    @Transactional
    public void syncFromTimetableEntriesBatch(Long festivalId, List<ArtistNameLineup> updates) {
        if (updates.isEmpty()) return;
        Map<String, ArtistFestival> byArtistName = artistFestivalRepository
                .findByFestivalIdOrderByLineupOrderAsc(festivalId).stream()
                .collect(Collectors.toMap(ArtistFestival::getArtistName, af -> af, (a, b) -> a));
        for (ArtistNameLineup update : updates) {
            if (update.artistName() == null || update.artistName().isBlank()) continue;
            ArtistFestival af = byArtistName.get(update.artistName());
            if (af != null) af.registerDay(update.lineup());
        }
    }

    // festivalId별로 "참여 아티스트 전원이 참여날짜+공연시간을 모두 등록했는지" 계산한다.
    // 관리자 목록 화면의 "타임테이블" 체크박스를 수동 토글 대신 실데이터 기준으로 자동 표시하기 위함
    // (festivalId → 완료 여부).
    public Map<Long, Boolean> computeTimetableCompleteMap(List<Long> festivalIds) {
        if (festivalIds.isEmpty()) return Map.of();

        Map<Long, List<ArtistFestival>> artistFestivalsByFestivalId =
                artistFestivalRepository.findByFestivalIdInGroupedByFestivalId(festivalIds);

        // 출연자 이름(크루 멤버 포함) → 실제로 타임테이블이 걸린 날짜 집합. 이름만으로 매칭하면
        // 출연일과 다른 날짜에 잘못 등록된 타임테이블도 "등록 완료"로 오판하므로,
        // 아래 isTimetableComplete()에서 날짜까지 정확히 일치하는지 확인한다.
        Map<Long, Map<String, Set<LocalDate>>> timetableDatesByFestivalAndArtist = new HashMap<>();
        for (TimetableEntry entry : timetableRepository.findByFestivalIdInWithArtist(festivalIds)) {
            Map<String, Set<LocalDate>> datesByPerformer = timetableDatesByFestivalAndArtist
                    .computeIfAbsent(entry.getFestivalId(), id -> new HashMap<>());
            entry.getPerformerNames().forEach(performer ->
                    datesByPerformer.computeIfAbsent(performer, name -> new HashSet<>()).add(entry.getFestivalDate()));
        }

        Map<Long, Boolean> result = new HashMap<>();
        for (Long festivalId : festivalIds) {
            result.put(festivalId, isTimetableComplete(
                    artistFestivalsByFestivalId.getOrDefault(festivalId, List.of()),
                    timetableDatesByFestivalAndArtist.getOrDefault(festivalId, Map.of())));
        }
        return result;
    }

    // 참여 아티스트가 한 명도 없으면 "등록 완료"로 보지 않는다(빈 목록에 대한 공허한 참 방지).
    // 여러 날 출연하면 모든 출연일에 타임테이블 항목이 있어야 완료로 인정한다.
    private boolean isTimetableComplete(List<ArtistFestival> artistFestivals,
                                         Map<String, Set<LocalDate>> timetableDatesByArtist) {
        if (artistFestivals.isEmpty()) return false;
        return artistFestivals.stream().allMatch(af ->
                !af.getDays().isEmpty()
                        && timetableDatesByArtist.getOrDefault(af.getArtistName(), Set.of())
                                .containsAll(af.getPerformanceDates()));
    }

    public List<ArtistNameOption> getArtistFestivalsWithEnName(Long festivalId) {
        return artistFestivalRepository.findByFestivalIdOrderByLineupOrderAsc(festivalId)
                .stream()
                .map(af -> new ArtistNameOption(af.getArtistName(), af.getArtistNameEn() != null ? af.getArtistNameEn() : ""))
                .toList();
    }

    public List<ArtistFestival> getAppearancesByArtistId(Long artistId) {
        return artistFestivalRepository.findByArtistIdOrderByFestivalStartDateDesc(artistId);
    }

    public boolean existsByIdAndArtistId(Long artistFestivalId, Long artistId) {
        return artistFestivalRepository.existsByIdAndArtistId(artistFestivalId, artistId);
    }

    public ArtistFestival getArtistFestivalByIdAndArtistId(Long artistFestivalId, Long artistId) {
        if (!artistFestivalRepository.existsByIdAndArtistId(artistFestivalId, artistId)) {
            throw new InvalidRequestException("해당 아티스트의 셋리스트가 아닙니다.");
        }
        return EntityLoader.getOrThrow(artistFestivalRepository::findByIdWithFestival, artistFestivalId, "아티스트 페스티벌");
    }

    @Transactional
    public void removeArtistFromFestival(Long festivalId, Long artistFestivalId) {
        ArtistFestival artistFestival = EntityLoader.getOrThrow(artistFestivalRepository::findById, artistFestivalId, "참여 정보");
        assertBelongsToFestival(artistFestival, festivalId);
        // 셋리스트는 운영자가 곡마다 입력한 데이터라 함께 지우지 않는다. 남아 있으면 DB도 삭제를 거부한다.
        if (artistFestivalSongRepository.existsByArtistFestivalId(artistFestivalId)) {
            throw new InvalidRequestException(SETLIST_REMAINS_MESSAGE);
        }
        artistFestivalRepository.delete(artistFestival);
    }

    private ArtistFestivalResponseDto toResponse(ArtistFestival af, Map<LocalDate, String> timetableDays) {
        List<PerformanceDayDto> days = effectiveDays(af, timetableDays).entrySet().stream()
                .map(day -> new PerformanceDayDto(day.getKey().toString(), day.getValue(),
                        timetableDays.containsKey(day.getKey())))
                .toList();
        PerformanceDayDto firstDay = days.isEmpty() ? new PerformanceDayDto(null, af.getStageName(), false) : days.get(0);
        return ArtistFestivalResponseDto.builder()
                .artistFestivalId(af.getId())
                .artistId(af.getArtistId())
                .artistName(af.getArtistName())
                .artistNameEn(af.getArtistNameEn())
                .artistGenre(af.getArtistGenreDisplayName())
                .profileImageUrl(fileStorageService.buildUrl(af.getArtistProfileImageKey()))
                .lineupOrder(af.getLineupOrder())
                .stageName(firstDay.stageName())
                .performanceDate(firstDay.date())
                .performanceDates(days.stream().map(PerformanceDayDto::date).toList())
                .days(days)
                .build();
    }
}
