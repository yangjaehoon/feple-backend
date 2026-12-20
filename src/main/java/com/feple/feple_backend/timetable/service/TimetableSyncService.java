package com.feple.feple_backend.timetable.service;

import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.stage.entity.Stage;
import com.feple.feple_backend.stage.repository.StageRepository;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ArtistFestival(아티스트 참여 정보)의 스테이지·날짜·아티스트명 변경을 타임테이블에 반영하는,
 * 타임테이블 도메인 측 API. ArtistFestivalService/ArtistServiceImpl이 TimetableRepository/
 * StageRepository를 직접 건드리지 않고 이 클래스를 통하도록 한다.
 * TimetableService에 두지 않은 이유: TimetableService가 이미 ArtistFestivalService를 의존하고 있어
 * (반대 방향 동기화 — broadcastLineupUpdate) 여기 메서드를 TimetableService에 추가하면 순환 의존이 생긴다.
 */
@Service
@RequiredArgsConstructor
public class TimetableSyncService {

    private final TimetableRepository timetableRepository;
    private final StageRepository stageRepository;

    /**
     * syncDays가 스테이지를 찾지 못해 예외를 던질 상황인지 미리 확인한다. 일괄 수정처럼 아티스트 단위로
     * 실패를 건너뛰어야 하는 호출부는, syncDays를 호출한 뒤 예외를 catch하는 대신 이 메서드로
     * 먼저 걸러야 한다 — syncDays는 별도 빈의 @Transactional이라 예외가 프록시 밖으로 나오는
     * 순간 호출부 트랜잭션이 rollback-only로 마킹되고, catch로 삼켜도 되돌릴 수 없다.
     */
    @Transactional(readOnly = true)
    public boolean canSyncStage(Long festivalId, String newStage, String oldStage) {
        if (newStage == null || newStage.equals(oldStage)) return true;
        return stageRepository.existsByFestivalIdAndName(festivalId, newStage);
    }

    // 라인업에서 바뀐 출연일을 그 날짜의 타임테이블 항목에만 반영한다. 다른 날짜의 공연은 건드리지 않는다.
    // TimetableService의 다른 변경 메서드와 동일하게 "timetable" 캐시(30분 TTL, key=festivalId)를
    // 비운다 — 여기서 빠뜨리면 라인업 그리드에서 바꾼 스테이지/날짜가 캐시 만료 전까지 반영 안 된다.
    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public void syncDays(Long festivalId, String artistName, List<LineupDayChange> changes) {
        // 옮기기 전 날짜로 미리 묶어 둔다 — 하나씩 조회하며 옮기면 두 날짜를 맞바꿀 때 공연이 한쪽으로 합쳐진다.
        Map<LocalDate, List<TimetableEntry>> entriesByDate = timetableRepository
                .findByFestivalIdAndArtistName(festivalId, artistName).stream()
                .collect(Collectors.groupingBy(TimetableEntry::getFestivalDate));
        for (LineupDayChange change : changes) {
            List<TimetableEntry> entries = entriesByDate.getOrDefault(change.previousDate(), List.of());
            if (entries.isEmpty()) continue;
            entries.forEach(entry -> entry.updateDate(change.newDate()));
            if (change.newStage() != null) {
                Stage stage = EntityLoader.getOrThrow(
                        name -> stageRepository.findByFestivalIdAndName(festivalId, name), change.newStage(), "스테이지");
                entries.forEach(entry -> entry.updateStage(stage));
            }
        }
    }

    // 타임테이블 항목은 artist(FK)가 연결돼 있지 않으면 아티스트명을 저장 시점 문자열로만
    // 갖고 있어, 관리자가 아티스트 이름을 바꿔도 자동 반영되지 않는다 — 참여 아티스트 카드가
    // ArtistFestival(항상 최신 이름)과 타임테이블(문자열 매칭)을 이름으로 매칭하는 과정에서
    // 참여일자가 조용히 사라지는 문제로 이어진다. 개명 시 festivalId별로 이 문자열을 갱신한다.
    @Transactional
    @CacheEvict(value = "timetable", key = "#festivalId")
    public void syncArtistName(Long festivalId, String oldName, String newName) {
        if (oldName == null || oldName.equals(newName)) return;
        timetableRepository.findByFestivalIdAndArtistName(festivalId, oldName)
                .forEach(entry -> entry.renameArtist(newName));
    }
}
