package com.feple.feple_backend.timetable.repository;

import com.feple.feple_backend.timetable.dto.TimetableInputBatch;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface TimetableRepository extends JpaRepository<TimetableEntry, Long> {

    /** 이 페스티벌의 공연 중 start~end 밖 날짜의 수 — 기간 수정 전 확인 경고용. */
    @Query("SELECT COUNT(t) FROM TimetableEntry t WHERE t.festival.id = :festivalId "
            + "AND (t.festivalDate < :start OR t.festivalDate > :end)")
    long countOutsidePeriod(@Param("festivalId") Long festivalId,
                            @Param("start") LocalDate start, @Param("end") LocalDate end);

    // 관리자 페스티벌 목록의 "타임테이블 없음" 필터
    @Query("SELECT DISTINCT t.festival.id FROM TimetableEntry t")
    Set<Long> findFestivalIdsWithEntries();

    // stage + artist + members + member.artist JOIN FETCH — N+1 방지
    @Query("SELECT DISTINCT t FROM TimetableEntry t LEFT JOIN FETCH t.stage LEFT JOIN FETCH t.artist LEFT JOIN FETCH t.members m LEFT JOIN FETCH m.artist WHERE t.festival.id = :festivalId ORDER BY t.festivalDate ASC, t.startTime ASC")
    List<TimetableEntry> findByFestivalIdWithStage(@Param("festivalId") Long festivalId);

    // "한 번에 입력" 건마다 저장한 공연 수(최근 입력부터)
    @Query("SELECT new com.feple.feple_backend.timetable.dto.TimetableInputBatch(t.inputBatchAt, COUNT(t)) "
            + "FROM TimetableEntry t WHERE t.festival.id = :festivalId AND t.inputBatchAt IS NOT NULL "
            + "GROUP BY t.inputBatchAt ORDER BY t.inputBatchAt DESC")
    List<TimetableInputBatch> findInputBatches(@Param("festivalId") Long festivalId);

    // 휴지통에 없는 페스티벌의 "종료 추정" 공연(최근 페스티벌부터, 페스티벌 안에서는 날짜·시간순).
    // 운영 항목(입장 시작 등)은 종료 시간이 원래 없어 빼고, 스테이지가 연결된 공연은 stageName이 null이다.
    @Query("SELECT t FROM TimetableEntry t JOIN FETCH t.festival f LEFT JOIN FETCH t.stage LEFT JOIN FETCH t.artist "
            + "WHERE t.endTimeEstimated = true AND f.deletedAt IS NULL "
            + "AND (t.stageName IS NULL OR t.stageName <> :announcementStage) "
            + "ORDER BY f.startDate DESC, f.id DESC, t.festivalDate ASC, t.startTime ASC")
    List<TimetableEntry> findEstimatedOnLiveFestivals(@Param("announcementStage") String announcementStage);
    @Query("SELECT t FROM TimetableEntry t WHERE t.festival.id = :festivalId AND t.artistName = :artistName")
    List<TimetableEntry> findByFestivalIdAndArtistName(@Param("festivalId") Long festivalId, @Param("artistName") String artistName);

    // stage + artist + members JOIN FETCH — getPerformerNames()에서 연관 접근 시 N+1 방지
    @Query("SELECT DISTINCT t FROM TimetableEntry t LEFT JOIN FETCH t.stage LEFT JOIN FETCH t.artist LEFT JOIN FETCH t.members m LEFT JOIN FETCH m.artist WHERE t.festival.id IN :festivalIds")
    List<TimetableEntry> findByFestivalIdInWithArtist(@Param("festivalIds") List<Long> festivalIds);

    // 스테이지 삭제 시: FK를 끊기 전에 삭제될 스테이지 이름을 stage_name에 스냅샷해
    // 해당 항목들이 무대 라벨을 잃지 않도록 한다 (FK 없는 항목의 폴백 문자열).
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("UPDATE TimetableEntry t SET t.stageName = :stageName, t.stage = null WHERE t.stage.id = :stageId")
    void detachStage(@Param("stageId") Long stageId, @Param("stageName") String stageName);
}
