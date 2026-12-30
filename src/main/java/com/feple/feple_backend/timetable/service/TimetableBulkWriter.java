package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artistcandidate.dto.AppearanceFields;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.artistcandidate.service.CandidateAppearanceBatch;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.KoreaClock;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.service.StageService;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.entity.PerformanceTime;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * TimetableBulkService가 해석한 줄을 한 트랜잭션으로 저장한다(자기 호출은 @Transactional이 무시돼 분리).
 * 등록되지 않은 아티스트의 줄은 후보 아티스트의 출연 기록으로 저장한다.
 */
@Component
@RequiredArgsConstructor
class TimetableBulkWriter {

    private static final String NO_STAGE = "스테이지 미지정";

    private final FestivalRepository festivalRepository;
    private final TimetableRepository timetableRepository;
    private final TimetableService timetableService;
    private final ArtistFestivalService artistFestivalService;
    private final AdminReviewService adminReviewService;
    private final StageService stageService;
    private final ArtistCandidateService artistCandidateService;

    /**
     * 저장할 공연과 저장됐을 때 보여줄 결과(row). 해석에 실패한 줄은 request가 없고 row가 실패 이유다.
     * createsStage면 줄의 스테이지가 아직 없어 저장할 때 새로 만든다. 후보로 저장할 줄은 artistId가 없고,
     * request의 아티스트 이름은 입력한 그대로이며 row에는 공연 시간·스테이지 설명만 있다.
     */
    record Draft(Long artistId, TimetableEntryRequestDto request, boolean createsStage, Row row) {

        static Draft rejected(Row failure) {
            return new Draft(null, null, false, failure);
        }

        static Draft candidate(TimetableEntryRequestDto request, boolean createsStage, Row row) {
            return new Draft(null, request, createsStage, row);
        }

        boolean isCandidate() {
            return artistId == null && request != null;
        }
    }

    // 페스티벌 행을 먼저 잠근다 — 응답이 늦어 같은 내용이 두 번 제출돼도 뒤 요청은 앞 요청이 저장한
    // 공연을 보고 건너뛴다. sourceUrl은 TimetableBulkService가 미리 확인한 값이다.
    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public List<Row> saveAll(Long festivalId, List<Draft> drafts, String sourceUrl) {
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌");
        Map<PerformanceKey, String> registered = stagesByPerformance(timetableRepository.findByFestivalIdWithStage(festivalId));
        List<Row> rows = new ArrayList<>();
        List<Draft> accepted = new ArrayList<>();
        for (Draft draft : drafts) {
            if (draft.request() == null || draft.isCandidate()) {
                // 후보 줄은 공연을 저장한 뒤 결과로 바꾼다(아래 recordCandidates)
                rows.add(draft.row());
            } else {
                Optional<Row> duplicate = findDuplicate(draft, registered);
                if (duplicate.isEmpty()) accepted.add(draft);
                rows.add(duplicate.orElse(draft.row()));
            }
        }
        List<Draft> candidates = drafts.stream().filter(Draft::isCandidate).toList();
        createMissingStages(festivalId, Stream.concat(accepted.stream(), candidates.stream()).toList());
        if (!accepted.isEmpty()) {
            save(festival, accepted);
            adminReviewService.markNeedsReview(AdminReviewTarget.LINEUP, festivalId, sourceUrl);
        }
        if (!candidates.isEmpty()) {
            // 후보 줄의 자리(해석할 때 넣어 둔 CANDIDATE 행)를 같은 순서로 저장 결과로 바꾼다
            Iterator<Row> recorded = recordCandidates(festival, candidates, sourceUrl).iterator();
            rows.replaceAll(row -> row.status() == Status.CANDIDATE ? recorded.next() : row);
        }
        return rows;
    }

    private List<Row> recordCandidates(Festival festival, List<Draft> candidates, String sourceUrl) {
        CandidateAppearanceBatch batch = artistCandidateService.startBatch(festival);
        return candidates.stream().map(draft -> recordCandidate(batch, draft, sourceUrl)).toList();
    }

    private static Row recordCandidate(CandidateAppearanceBatch batch, Draft draft, String sourceUrl) {
        Row placeholder = draft.row();
        try {
            return batch.record(draft.request().getArtistName(), toAppearance(draft.request(), sourceUrl))
                    .toRow(placeholder.input(), placeholder.detail());
        } catch (InvalidRequestException e) {
            return Row.failed(placeholder.input(), e.getMessage());
        }
    }

    private static AppearanceFields toAppearance(TimetableEntryRequestDto request, String sourceUrl) {
        PerformanceTime time = PerformanceTime.of(request.getStartTime(), request.getEndTime());
        String stage = request.getStageName() == null || request.getStageName().isEmpty() ? null : request.getStageName();
        return new AppearanceFields(request.getFestivalDate(), stage, time.start(), time.end(), time.estimated(),
                sourceUrl);
    }

    // 같은 스테이지를 대소문자·공백만 다르게 여러 줄에 적어도 하나만 만든다. 페스티벌 행을 잠근 뒤라
    // 같은 내용이 동시에 제출돼도 두 번 만들지 않는다.
    private void createMissingStages(Long festivalId, List<Draft> drafts) {
        if (drafts.stream().noneMatch(Draft::createsStage)) return;
        Map<String, String> stageNames = stageService.getStages(festivalId).stream()
                .collect(Collectors.toMap(stage -> ArtistNameMatcher.normalize(stage.getName()), Stage::getName,
                        (first, second) -> first));
        drafts.stream().filter(Draft::createsStage).map(Draft::request).forEach(request -> request.setStageName(
                stageNames.computeIfAbsent(ArtistNameMatcher.normalize(request.getStageName()),
                        key -> stageService.createStage(festivalId, request.getStageName()).getName())));
    }

    private static PerformanceKey keyOf(TimetableEntryRequestDto request) {
        return PerformanceKey.of(request.getFestivalDate(), request.getArtistName(), request.getStartTime());
    }

    // 등록된 공연마다 스테이지 이름(같은 입력 안의 앞줄도 넣어 비교할 수 있게 고칠 수 있는 Map)
    private static Map<PerformanceKey, String> stagesByPerformance(List<TimetableEntry> entries) {
        Map<PerformanceKey, String> stages = new HashMap<>();
        entries.forEach(entry -> stages.putIfAbsent(
                PerformanceKey.of(entry.getFestivalDate(), entry.getArtistName(), entry.getStartTime()),
                stageLabel(entry.getStageName())));
        return stages;
    }

    /**
     * 같은 아티스트(별명으로 적어도 같은 사람)가 같은 날짜·시작 시간에 이미 있으면 같은 공연이다. 스테이지까지
     * 같으면 건너뛰고, 다르면 잘못 넣은 스테이지를 고치려던 것일 수 있어 조용히 건너뛰지 않고 실패로 알린다.
     */
    private static Optional<Row> findDuplicate(Draft draft, Map<PerformanceKey, String> registered) {
        TimetableEntryRequestDto request = draft.request();
        String stage = stageLabel(request.getStageName());
        String existing = registered.putIfAbsent(keyOf(request), stage);
        if (existing == null) return Optional.empty();
        String slot = request.getArtistName() + " · " + request.getFestivalDate() + " " + request.getStartTime();
        if (ArtistNameMatcher.normalize(existing).equals(ArtistNameMatcher.normalize(stage))) {
            return Optional.of(Row.skipped(draft.row().input(), "이미 등록된 공연입니다: " + slot + " · " + existing));
        }
        return Optional.of(Row.failed(draft.row().input(), "같은 아티스트가 같은 날짜·시작 시간에 다른 스테이지로 이미 등록돼 있습니다: "
                + slot + " (등록: " + existing + ", 입력: " + stage + "). 스테이지를 바꾸려면 타임테이블에서 그 공연을 수정해주세요."));
    }

    private static String stageLabel(String stageName) {
        return stageName == null || stageName.isEmpty() ? NO_STAGE : stageName;
    }

    // 라인업에 먼저 넣어야 공연을 저장할 때 출연일·스테이지가 라인업에 함께 등록된다.
    private void save(Festival festival, List<Draft> drafts) {
        artistFestivalService.linkArtistsToFestival(festival.getId(),
                drafts.stream().map(Draft::artistId).distinct().toList());
        // 같은 입력 건의 공연은 같은 시각을 남겨, 잘못 넣었을 때 한꺼번에 지울 수 있게 한다
        LocalDateTime inputAt = LocalDateTime.now(KoreaClock.ZONE).truncatedTo(ChronoUnit.MICROS);
        drafts.forEach(draft -> timetableService.createEntry(festival, draft.request(), inputAt));
    }
}
