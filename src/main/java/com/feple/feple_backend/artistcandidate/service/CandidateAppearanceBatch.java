package com.feple.feple_backend.artistcandidate.service;

import com.feple.feple_backend.artistcandidate.dto.AppearanceFields;
import com.feple.feple_backend.artistcandidate.dto.CandidateRecordOutcome;
import com.feple.feple_backend.artistcandidate.entity.AppearanceSlot;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateAppearance;
import com.feple.feple_backend.artistcandidate.repository.ArtistCandidateRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;

/**
 * 한 페스티벌의 일괄 입력에서 등록되지 않은 아티스트의 줄을 후보 출연 기록으로 저장한다. 후보를 한 번만
 * 읽어 두고 줄마다 메모리에서 비교하므로, 같은 입력 안에서 처음 나온 이름도 다음 줄부터는 같은 후보에 붙는다.
 * 호출하는 쪽의 트랜잭션 안에서, 페스티벌 행을 잠근 뒤 써야 같은 내용이 동시에 제출돼도 같은 기록이 두 번
 * 생기지 않는다. 잠금 순서는 언제나 페스티벌 → 후보다(CandidateLocks).
 */
public final class CandidateAppearanceBatch {

    private final ArtistCandidateRepository repository;
    private final Festival festival;
    private final List<ArtistCandidate> candidates;

    CandidateAppearanceBatch(ArtistCandidateRepository repository, Festival festival, List<ArtistCandidate> candidates) {
        this.repository = repository;
        this.festival = festival;
        this.candidates = new ArrayList<>(candidates);
    }

    /**
     * name과 이름·영문명·별명이 같은 후보에 기록을 붙이고, 없으면 후보를 새로 만든다. 같은 기록이 이미 있으면
     * 건너뛴다. 이름이 같은 후보가 여러 명이면 어느 쪽인지 알 수 없으니 저장하지 않는다.
     */
    public CandidateRecordOutcome record(String name, AppearanceFields fields) {
        ArtistCandidate candidate = findOrCreate(name);
        AppearanceSlot slot = new AppearanceSlot(festival.getId(), fields.date(), fields.startTime());
        boolean added = !candidate.hasAppearance(slot);
        if (added) {
            candidate.addAppearance(toAppearance(fields));
        }
        return new CandidateRecordOutcome(candidate.getName(), candidate.getFestivalCount(), added);
    }

    private ArtistCandidate findOrCreate(String name) {
        List<ArtistCandidate> matched = candidates.stream().filter(candidate -> candidate.hasName(name)).toList();
        if (matched.size() > 1) {
            throw new InvalidRequestException(
                    "이름이 같은 후보가 여러 명입니다. 후보 아티스트 화면에서 하나로 합친 뒤 다시 입력해주세요: " + name);
        }
        if (!matched.isEmpty()) return matched.get(0);
        ArtistCandidate created = create(name);
        candidates.add(created);
        return created;
    }

    // 다른 페스티벌의 일괄 입력이 같은 이름을 동시에 만들어도 후보가 하나만 생기게 upsert로 만든다
    private ArtistCandidate create(String name) {
        String trimmed = ArtistCandidate.requireName(name);
        String key = ArtistCandidate.keyOf(trimmed);
        repository.insertIfAbsent(trimmed, key);
        ArtistCandidate candidate = repository.findByNameKeyForUpdate(key)
                .orElseThrow(() -> new IllegalStateException("방금 만든 후보를 찾지 못했습니다: " + key));
        // 등록 완료된 후보는 비교 대상에서 빠지므로 같은 이름이 여기서 다시 나온다 — 그 이름의 아티스트가
        // 이름이 바뀌었거나 삭제된 경우다. 등록 완료된 후보에 기록을 쌓지 않는다.
        if (candidate.isRegistered()) {
            throw new InvalidRequestException("이미 아티스트로 등록된 후보와 이름이 같습니다. "
                    + "등록된 아티스트의 이름·별명을 확인하거나, 필요 없는 후보면 후보 아티스트 화면에서 삭제해주세요: "
                    + trimmed);
        }
        return candidate;
    }

    private CandidateAppearance toAppearance(AppearanceFields fields) {
        return CandidateAppearance.builder()
                .festival(festival)
                .performanceDate(fields.date())
                .stageName(fields.stageName())
                .startTime(fields.startTime())
                .endTime(fields.endTime())
                .endTimeEstimated(fields.endTimeEstimated())
                .sourceUrl(fields.sourceUrl())
                .build();
    }
}
