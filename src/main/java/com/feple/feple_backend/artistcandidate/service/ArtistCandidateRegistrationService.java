package com.feple.feple_backend.artistcandidate.service;

import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artist.service.ArtistService;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.global.bulk.BulkResult;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 후보를 정식 아티스트로 만든다. 아티스트 생성(또는 기존 아티스트 선택), 출연 기록 이전, 후보 상태 변경을
 * 한 트랜잭션으로 처리한다. 이미 같은 공연이 있는 기록은 건너뛰고 결과에 남긴다.
 */
@Service
@RequiredArgsConstructor
public class ArtistCandidateRegistrationService {

    private final CandidateLocks candidateLocks;
    private final ArtistAdminService artistAdminService;
    private final ArtistService artistService;
    private final CandidateAppearanceTransfer transfer;

    /**
     * 등록 결과. transfer는 출연 기록마다 옮겼는지·건너뛰었는지, reviewFestivals는 라인업을 "검수 필요"로
     * 표시한 페스티벌 이름이다.
     */
    public record Result(Long artistId, String artistName, BulkResult transfer, List<String> reviewFestivals) {

        /** 화면 상단 메시지. 라인업 검수 상태가 바뀐 페스티벌이 있으면 함께 알린다. */
        public String successMessage(String done) {
            if (reviewFestivals.isEmpty()) return done;
            return done + " 옮긴 페스티벌의 라인업은 '검수 필요'로 표시됩니다(이미 검수 완료인 곳은 그대로): "
                    + String.join(", ", reviewFestivals);
        }
    }

    /** 새 아티스트를 만들고 후보의 출연 기록을 옮긴다. 프로필 이미지는 dto에 이미 올려 둔 키를 쓴다. */
    @Transactional
    public Result registerAsNewArtist(Long candidateId, ArtistRequestDto dto) {
        ArtistCandidate candidate = lockPending(candidateId);
        // 타임테이블은 이름으로 라인업과 연결된다 — 앞뒤 공백이 남으면 서로 다른 이름이 된다
        dto.setName(dto.getName().strip());
        Long artistId = artistAdminService.createArtist(dto);
        return complete(candidate, new CandidateAppearanceTransfer.Target(artistId, dto.getName()));
    }

    /**
     * 이미 등록된 아티스트로 후보를 합친다. 후보의 이름·영문명·별명은 그 아티스트의 별명에 더해, 다음에 같은
     * 표기로 입력해도 그 아티스트로 찾게 한다.
     */
    @Transactional
    public Result mergeIntoArtist(Long candidateId, Long artistId) {
        ArtistCandidate candidate = lockPending(candidateId);
        ArtistResponseDto artist = artistService.getArtistById(artistId);
        artistAdminService.addAliases(artistId, candidate.allNames());
        return complete(candidate, new CandidateAppearanceTransfer.Target(artistId, artist.getName()));
    }

    // 일괄 입력과 같은 순서(출연 페스티벌 → 후보)로 잠근다. 같은 후보를 동시에 두 번 등록하지 못하게도 한다.
    private ArtistCandidate lockPending(Long candidateId) {
        ArtistCandidate candidate = candidateLocks.lock(List.of(candidateId)).get(candidateId);
        candidate.requireNotRegistered();
        return candidate;
    }

    private Result complete(ArtistCandidate candidate, CandidateAppearanceTransfer.Target target) {
        CandidateAppearanceTransfer.Outcome outcome = transfer.transfer(target, candidate.getAppearances());
        candidate.markRegistered(target.artistId());
        return new Result(target.artistId(), target.artistName(), new BulkResult(outcome.rows()),
                outcome.reviewFestivals());
    }
}
