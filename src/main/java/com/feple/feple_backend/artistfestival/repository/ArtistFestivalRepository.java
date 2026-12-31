package com.feple.feple_backend.artistfestival.repository;

import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ArtistFestivalRepository extends JpaRepository<ArtistFestival, Long> {

    // 검수 모아 보기에서 셋리스트 항목의 아티스트·페스티벌 이름을 한 번에 읽는다
    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.artist JOIN FETCH af.festival WHERE af.id IN :ids")
    List<ArtistFestival> findAllWithArtistAndFestivalByIdIn(@Param("ids") Collection<Long> ids);

    // 관리자 페스티벌 목록의 "라인업 없음" 필터. 삭제된 아티스트만 남은 라인업은 없는 것으로 본다.
    @Query("SELECT DISTINCT af.festival.id FROM ArtistFestival af WHERE af.artist.deletedAt IS NULL")
    Set<Long> findFestivalIdsWithLineup();

    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.festival WHERE af.id = :id")
    Optional<ArtistFestival> findByIdWithFestival(@Param("id") Long id);

    @Query("SELECT af FROM ArtistFestival af WHERE af.festival.id = :festivalId")
    List<ArtistFestival> findByFestivalId(@Param("festivalId") Long festivalId);

    /** 이 페스티벌 라인업(휴지통 아티스트 제외)의 출연일 중 start~end 밖 날짜의 수 — 기간 수정 전 확인 경고용. */
    @Query("SELECT COUNT(d) FROM ArtistFestivalDay d WHERE d.artistFestival.festival.id = :festivalId "
            + "AND d.artistFestival.artist.deletedAt IS NULL "
            + "AND (d.performanceDate < :start OR d.performanceDate > :end)")
    long countPerformanceDaysOutsidePeriod(@Param("festivalId") Long festivalId,
                                           @Param("start") LocalDate start,
                                           @Param("end") LocalDate end);

    /** 셋리스트 저장이 동시에 두 번 제출돼도 순서대로 처리되도록 참여 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT af FROM ArtistFestival af WHERE af.id = :id")
    Optional<ArtistFestival> findByIdForUpdate(@Param("id") Long id);

    /** findByIdForUpdate의 페스티벌 전체 버전. 교착을 피하도록 항상 id 순으로 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT af FROM ArtistFestival af WHERE af.festival.id = :festivalId ORDER BY af.id ASC")
    List<ArtistFestival> lockByFestivalId(@Param("festivalId") Long festivalId);

    /** 삭제되지 않은 페스티벌 중 셋리스트가 비어 있는 출연이 하나라도 있는 아티스트 */
    @Query("SELECT DISTINCT af.artist.id FROM ArtistFestival af "
            + "WHERE af.festival.deletedAt IS NULL AND NOT EXISTS (SELECT 1 FROM ArtistFestivalSong afs WHERE afs.artistFestival = af)")
    Set<Long> findArtistIdsWithoutSetlist();

    // artist JOIN FETCH — getLineup()에서 af.getArtist() 접근 시 N+1 방지
    // 소프트 삭제된 아티스트/페스티벌은 라인업·일정 화면에서 제외 (연결 자체는 남아있어 복구 시 다시 노출됨)
    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.artist a WHERE af.festival.id = :festivalId AND a.deletedAt IS NULL ORDER BY af.lineupOrder ASC")
    List<ArtistFestival> findByFestivalIdOrderByLineupOrderAsc(@Param("festivalId") Long festivalId);

    // 실제 노출 날짜(첫 출연일 우선) 기준 정렬은 ArtistScheduleService가 응답을 만든 뒤 수행한다.
    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.festival f WHERE af.artist.id = :artistId AND f.deletedAt IS NULL ORDER BY f.startDate ASC")
    List<ArtistFestival> findByArtistIdOrderByFestivalStartDateAsc(@Param("artistId") Long artistId);

    // festival JOIN FETCH — getArtistSchedule()에서 af.getFestival() 접근 시 N+1 방지
    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.festival f WHERE af.artist.id = :artistId AND f.deletedAt IS NULL ORDER BY af.festival.startDate DESC")
    List<ArtistFestival> findByArtistIdOrderByFestivalStartDateDesc(@Param("artistId") Long artistId);

    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.artist a WHERE af.festival.id IN :festivalIds AND a.deletedAt IS NULL ORDER BY af.lineupOrder ASC")
    List<ArtistFestival> findByFestivalIdInWithArtist(@Param("festivalIds") List<Long> festivalIds);

    // findByFestivalIdInWithArtist 결과를 festivalId로 묶는 로직이 ArtistScheduleService(공동출연자 조회)와
    // ArtistFestivalService(타임테이블 완료 여부 계산) 양쪽에서 동일하게 필요해 여기로 추출.
    default Map<Long, List<ArtistFestival>> findByFestivalIdInGroupedByFestivalId(List<Long> festivalIds) {
        return findByFestivalIdInWithArtist(festivalIds).stream()
                .collect(Collectors.groupingBy(ArtistFestival::getFestivalId));
    }

    @Query("SELECT af FROM ArtistFestival af JOIN FETCH af.artist WHERE af.festival.id = :festivalId AND af.artist.name = :artistName")
    Optional<ArtistFestival> findByFestivalIdAndArtistName(@Param("festivalId") Long festivalId, @Param("artistName") String artistName);

    @Query("SELECT CASE WHEN COUNT(af) > 0 THEN TRUE ELSE FALSE END FROM ArtistFestival af WHERE af.festival.id = :festivalId AND af.artist.id = :artistId")
    boolean existsByFestivalIdAndArtistId(@Param("festivalId") Long festivalId, @Param("artistId") Long artistId);

    @Query("SELECT CASE WHEN COUNT(af) > 0 THEN TRUE ELSE FALSE END FROM ArtistFestival af WHERE af.id = :id AND af.artist.id = :artistId")
    boolean existsByIdAndArtistId(@Param("id") Long id, @Param("artistId") Long artistId);
}
