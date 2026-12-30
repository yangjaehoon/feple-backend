package com.feple.feple_backend.artistcandidate.service;

import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.repository.ArtistCandidateRepository;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 후보를 바꾸는 작업(등록·병합·합치기)의 잠금. 일괄 입력은 페스티벌 행을 잠근 뒤 후보에 기록을 붙이므로
 * (기록 INSERT가 FK 확인으로 후보 행에 공유 잠금을 건다) 여기서도 같은 순서로 — 후보의 출연 페스티벌을
 * id 순서로 먼저 잠그고, 그다음 후보를 id 순서로 잠근다. 순서가 반대면 InnoDB가 교착을 감지해 한쪽을 끊는다.
 *
 * 페스티벌 목록을 읽은 뒤 후보를 잠그기 전에 다른 페스티벌의 기록이 커밋되면 그 페스티벌은 나중에(이전할 때)
 * 잠그게 되지만, 그 기록을 넣은 요청은 이미 커밋해 그 페스티벌의 잠금을 놓았으므로 교착이 생기지 않는다.
 * 아직 커밋하지 않은 요청의 기록은 보이지 않으니 그 페스티벌은 잠그지 않는다.
 */
@Component
@RequiredArgsConstructor
class CandidateLocks {

    private final ArtistCandidateRepository repository;
    private final FestivalRepository festivalRepository;

    /** id → 잠근 후보. 없는 후보가 있으면 실패한다. 부르는 쪽의 트랜잭션이 끝날 때까지 잠금이 유지된다. */
    Map<Long, ArtistCandidate> lock(Collection<Long> candidateIds) {
        lockFestivals(candidateIds);
        Map<Long, ArtistCandidate> locked = new LinkedHashMap<>();
        new TreeSet<>(candidateIds).forEach(id ->
                locked.put(id, EntityLoader.getOrThrow(repository::findByIdForUpdate, id, "후보 아티스트")));
        return locked;
    }

    /** {@link #lock}과 같은 순서로 잠그되, 이미 지워진 후보는 건너뛴다(일괄 삭제용). */
    Map<Long, ArtistCandidate> lockExisting(Collection<Long> candidateIds) {
        lockFestivals(candidateIds);
        Map<Long, ArtistCandidate> locked = new LinkedHashMap<>();
        new TreeSet<>(candidateIds).forEach(id ->
                repository.findByIdForUpdate(id).ifPresent(candidate -> locked.put(id, candidate)));
        return locked;
    }

    private void lockFestivals(Collection<Long> candidateIds) {
        new TreeSet<>(repository.findFestivalIds(candidateIds))
                .forEach(festivalId -> EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌"));
    }
}
