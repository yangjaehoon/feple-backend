package com.feple.feple_backend.artistcandidate.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.feple.feple_backend.artist.event.ArtistDeletedEvent;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.repository.ArtistCandidateRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ArtistCandidateServiceTest {

    @Mock ArtistCandidateRepository repository;
    @Mock CandidateLocks candidateLocks;
    @InjectMocks ArtistCandidateService service;

    @Test
    void 후보를_잠근_뒤_출연_기록째_삭제한다() {
        ArtistCandidate candidate = ArtistCandidate.create("오타밴드");
        given(candidateLocks.lock(List.of(5L))).willReturn(Map.of(5L, candidate));

        service.delete(5L);

        then(repository).should().delete(candidate);
    }

    @Test
    void 아티스트가_삭제되면_그_아티스트로_등록된_후보도_지운다() {
        ArtistCandidate candidate = ArtistCandidate.create("새밴드");
        candidate.markRegistered(295L);
        given(repository.findByRegisteredArtistId(295L)).willReturn(List.of(candidate));

        service.onArtistDeleted(new ArtistDeletedEvent(295L));

        then(repository).should().deleteAll(List.of(candidate));
    }
}
