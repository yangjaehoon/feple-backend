package com.feple.feple_backend.artistcandidate.repository;

import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 후보는 관리자가 직접 쌓는 데이터라 많아야 수백 명이다. 출연 페스티벌 수·이름 비교를 메모리에서 하기 위해
 * 출연 기록까지 한 번에 가져온다.
 */
public interface ArtistCandidateRepository extends JpaRepository<ArtistCandidate, Long> {

    // 일괄 입력에서 이름을 비교할 후보. 등록 완료된 후보의 이름은 이미 정식 아티스트가 갖고 있다.
    @Query("SELECT DISTINCT c FROM ArtistCandidate c LEFT JOIN FETCH c.appearances "
            + "WHERE c.status <> com.feple.feple_backend.artistcandidate.entity.CandidateStatus.REGISTERED")
    List<ArtistCandidate> findUnregisteredWithAppearances();

    @Query("SELECT DISTINCT c FROM ArtistCandidate c LEFT JOIN FETCH c.appearances a LEFT JOIN FETCH a.festival "
            + "WHERE (:status IS NULL OR c.status = :status)")
    List<ArtistCandidate> findAllWithAppearances(@Param("status") CandidateStatus status);

    @Query("SELECT DISTINCT c FROM ArtistCandidate c LEFT JOIN FETCH c.appearances a LEFT JOIN FETCH a.festival "
            + "WHERE c.id = :id")
    Optional<ArtistCandidate> findByIdWithAppearances(@Param("id") Long id);

    // 등록·병합·합치기를 같은 후보에 동시에 두 번 하지 않게 잠근다(아티스트가 둘 생기는 것을 막는다).
    // 출연 기록도 잠금 읽기로 함께 가져와, 트랜잭션 스냅샷 이후 다른 요청이 커밋한 기록까지 옮긴다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ArtistCandidate c LEFT JOIN FETCH c.appearances WHERE c.id = :id")
    Optional<ArtistCandidate> findByIdForUpdate(@Param("id") Long id);

    /**
     * 후보를 만든다. 서로 다른 페스티벌의 일괄 입력이 같은 새 이름을 동시에 저장하면, 뒤 요청은 유니크 키에서
     * 앞 요청의 커밋을 기다렸다가 아무것도 바꾸지 않는다 — "읽고 없으면 INSERT"는 둘 다 INSERT해 후보가
     * 둘 생기고, 유니크 위반을 잡더라도 트랜잭션이 rollback-only가 돼 일괄 입력 전체가 실패한다.
     */
    @Modifying
    @Query(value = "INSERT INTO artist_candidate (name, name_key, status, created_at, updated_at) "
            + "VALUES (:name, :nameKey, 'PENDING', NOW(6), NOW(6)) "
            + "ON DUPLICATE KEY UPDATE id = id",
            nativeQuery = true)
    void insertIfAbsent(@Param("name") String name, @Param("nameKey") String nameKey);

    @Query("SELECT c FROM ArtistCandidate c WHERE c.registeredArtistId = :artistId")
    List<ArtistCandidate> findByRegisteredArtistId(@Param("artistId") Long artistId);

    // insertIfAbsent 직후에 읽는다. REPEATABLE READ의 일반 SELECT는 트랜잭션 시작 시점의 스냅샷을 읽어 다른
    // 요청이 방금 커밋한 후보를 못 보므로, 최신 행을 읽는 잠금 읽기로 가져온다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ArtistCandidate c LEFT JOIN FETCH c.appearances WHERE c.nameKey = :nameKey")
    Optional<ArtistCandidate> findByNameKeyForUpdate(@Param("nameKey") String nameKey);

    // 일괄 제외 — 후보 상태인 것만 바꾼다. 행 단위 UPDATE라 동시에 끝난 등록·병합의 값을 덮어쓰지 않는다.
    @Modifying
    @Query("UPDATE ArtistCandidate c SET c.status = com.feple.feple_backend.artistcandidate.entity.CandidateStatus.IGNORED, "
            + "c.updatedAt = CURRENT_TIMESTAMP "
            + "WHERE c.id IN :ids AND c.status = com.feple.feple_backend.artistcandidate.entity.CandidateStatus.PENDING")
    int ignorePending(@Param("ids") Collection<Long> ids);

    // 관리자가 후보를 직접 추가할 때 같은 이름(대소문자·띄어쓰기 무시)의 후보가 있는지 본다
    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN TRUE ELSE FALSE END FROM ArtistCandidate c WHERE c.nameKey = :nameKey")
    boolean existsByNameKey(@Param("nameKey") String nameKey);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN TRUE ELSE FALSE END FROM ArtistCandidate c "
            + "WHERE c.nameKey = :nameKey AND c.id <> :id")
    boolean existsByNameKeyAndIdNot(@Param("nameKey") String nameKey, @Param("id") Long id);

    // 후보를 바꾸기 전에 그 후보들의 출연 페스티벌을 먼저 잠그기 위해 쓴다(잠금 순서는 CandidateLocks 참고)
    @Query("SELECT DISTINCT a.festival.id FROM CandidateAppearance a WHERE a.candidate.id IN :candidateIds")
    List<Long> findFestivalIds(@Param("candidateIds") Collection<Long> candidateIds);

    // 저장 확인용 — 이 페스티벌에 남은 후보 출연 기록 수
    @Query("SELECT COUNT(a) FROM CandidateAppearance a WHERE a.festival.id = :festivalId")
    long countAppearancesInFestival(@Param("festivalId") Long festivalId);
}
