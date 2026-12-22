package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.service.StageService;
import com.feple.feple_backend.timetable.dto.TimetableEntryRequestDto;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** TimetableBulkService가 해석한 줄을 한 트랜잭션으로 저장한다(자기 호출은 @Transactional이 무시돼 분리). */
@Component
@RequiredArgsConstructor
class TimetableBulkWriter {

    private final FestivalRepository festivalRepository;
    private final TimetableRepository timetableRepository;
    private final TimetableService timetableService;
    private final ArtistFestivalService artistFestivalService;
    private final AdminReviewService adminReviewService;
    private final StageService stageService;

    /**
     * 저장할 공연과 저장됐을 때 보여줄 결과(row). 해석에 실패한 줄은 request가 없고 row가 실패 이유다.
     * createsStage면 줄의 스테이지가 아직 없어 저장할 때 새로 만든다.
     */
    record Draft(Long artistId, TimetableEntryRequestDto request, boolean createsStage, Row row) {

        static Draft rejected(Row failure) {
            return new Draft(null, null, false, failure);
        }
    }

    // 같은 아티스트가 같은 날 다른 시간에 또 공연할 수 있으므로 시작 시간까지 같아야 중복이다
    private record PerformanceKey(LocalDate date, String artistName, LocalTime start) {

        static PerformanceKey of(LocalDate date, String artistName, LocalTime start) {
            return new PerformanceKey(date, ArtistNameMatcher.normalize(artistName), start);
        }
    }

    // 페스티벌 행을 먼저 잠근다 — 응답이 늦어 같은 내용이 두 번 제출돼도 뒤 요청은 앞 요청이 저장한
    // 공연을 보고 건너뛴다.
    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public List<Row> saveAll(Long festivalId, List<Draft> drafts, String sourceUrl) {
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌");
        Set<PerformanceKey> registered = timetableRepository.findByFestivalIdWithStage(festivalId).stream()
                .map(entry -> PerformanceKey.of(entry.getFestivalDate(), entry.getArtistName(), entry.getStartTime()))
                .collect(Collectors.toSet());
        List<Row> rows = new ArrayList<>();
        List<Draft> accepted = new ArrayList<>();
        for (Draft draft : drafts) {
            if (draft.request() == null) {
                rows.add(draft.row());
            } else if (!registered.add(keyOf(draft.request()))) {
                rows.add(Row.skipped(draft.row().input(), "같은 날짜·시작 시간에 이미 등록된 공연입니다."));
            } else {
                accepted.add(draft);
                rows.add(draft.row());
            }
        }
        if (!accepted.isEmpty()) {
            createMissingStages(festivalId, accepted);
            save(festival, accepted);
            adminReviewService.markNeedsReview(AdminReviewTarget.LINEUP, festivalId, sourceUrl);
        }
        return rows;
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

    // 라인업에 먼저 넣어야 공연을 저장할 때 출연일·스테이지가 라인업에 함께 등록된다.
    private void save(Festival festival, List<Draft> drafts) {
        artistFestivalService.linkArtistsToFestival(festival.getId(),
                drafts.stream().map(Draft::artistId).distinct().toList());
        drafts.forEach(draft -> timetableService.createEntry(festival, draft.request()));
    }
}
