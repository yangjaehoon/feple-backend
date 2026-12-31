package com.feple.feple_backend.artistcandidate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.event.ArtistDeletedEvent;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateNames;
import com.feple.feple_backend.artistcandidate.entity.CandidateStatus;
import com.feple.feple_backend.artistcandidate.repository.ArtistCandidateRepository;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ArtistCandidateServiceTest {

    @Mock ArtistCandidateRepository repository;
    @Mock CandidateLocks candidateLocks;
    @Mock ArtistAdminService artistAdminService;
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

    // ── 직접 추가 ──────────────────────────────────────────────────────────

    @Test
    void 후보를_직접_추가하면_이름_영문명_별명을_저장하고_id를_돌려준다() {
        given(repository.existsByNameKey("실리카겔")).willReturn(false);
        given(artistAdminService.findDuplicates(any())).willReturn(List.of());
        given(repository.saveAndFlush(any())).willAnswer(invocation -> withId(invocation.getArgument(0), 7L));

        Long id = service.create(new CandidateNames(" 실리카겔 ", "Silica Gel", "실카"));

        assertThat(id).isEqualTo(7L);
        then(repository).should().saveAndFlush(argThat(candidate ->
                candidate.getName().equals("실리카겔") && "Silica Gel".equals(candidate.getNameEn())
                        && candidate.getStatus() == CandidateStatus.PENDING));
    }

    @Test
    void 같은_이름의_후보가_있으면_추가하지_않는다() {
        given(repository.existsByNameKey("실리카겔")).willReturn(true);

        assertThatThrownBy(() -> service.create(new CandidateNames("실리 카겔", null, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("같은 이름의 후보가 이미 있습니다");
        then(repository).should(never()).saveAndFlush(any());
    }

    @Test
    void 다른_후보의_별명과_이름이_겹치면_추가하지_않는다() {
        ArtistCandidate iu = ArtistCandidate.create("아이유");
        iu.updateNames(new CandidateNames("아이유", null, "IU"));
        given(repository.existsByNameKey("iu")).willReturn(false);
        given(repository.findUnregisteredWithAppearances()).willReturn(List.of(iu));

        assertThatThrownBy(() -> service.create(new CandidateNames("IU", null, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("다른 후보와 이름·영문명·별명이 겹칩니다")
                .hasMessageContaining("아이유");
        then(repository).should(never()).saveAndFlush(any());
    }

    @Test
    void 새_후보의_별명이_다른_후보의_이름과_겹쳐도_추가하지_않는다() {
        given(repository.existsByNameKey("새이름")).willReturn(false);
        given(repository.findUnregisteredWithAppearances()).willReturn(List.of(ArtistCandidate.create("옛이름")));

        assertThatThrownBy(() -> service.create(new CandidateNames("새이름", null, "옛 이름")))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("옛이름");
    }

    @Test
    void 이미_등록된_아티스트와_이름이_겹치면_추가하지_않는다() {
        given(repository.existsByNameKey("잔나비")).willReturn(false);
        given(artistAdminService.findDuplicates(any()))
                .willReturn(List.of(ArtistResponseDto.builder().name("잔나비").build()));

        assertThatThrownBy(() -> service.create(new CandidateNames("잔나비", null, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("이미 등록된 아티스트")
                .hasMessageContaining("잔나비");
        then(repository).should(never()).saveAndFlush(any());
    }

    @Test
    void 확인_직후_같은_이름의_후보가_생겨_유니크_키에_걸리면_같은_안내로_거부한다() {
        given(repository.existsByNameKey("새밴드")).willReturn(false);
        given(artistAdminService.findDuplicates(any())).willReturn(List.of());
        given(repository.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.create(new CandidateNames("새밴드", null, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("같은 이름의 후보가 이미 있습니다");
    }

    // ── 이름 고치기 ────────────────────────────────────────────────────────

    @Test
    void 이름을_고치면_잠근_뒤_저장한다() {
        ArtistCandidate candidate = withId(ArtistCandidate.create("오타밴드"), 5L);
        given(candidateLocks.lock(List.of(5L))).willReturn(Map.of(5L, candidate));
        given(repository.findUnregisteredWithAppearances()).willReturn(List.of(candidate));
        given(artistAdminService.findDuplicates(any())).willReturn(List.of());

        service.updateNames(5L, new CandidateNames("새밴드", "New Band", "오타밴드"));

        assertThat(candidate.getName()).isEqualTo("새밴드");
        assertThat(candidate.getNameEn()).isEqualTo("New Band");
    }

    // 회귀: 이름 고치기는 name_key만 확인해, 다른 후보의 별명과 겹치는 영문명을 넣으면 그 이름이 든
    // 일괄 입력 줄이 전부 "같은 이름의 후보가 여럿" 오류로 실패했다.
    @Test
    void 고친_이름이_다른_후보의_별명과_겹치면_거부한다() {
        ArtistCandidate target = withId(ArtistCandidate.create("새밴드"), 5L);
        ArtistCandidate other = withId(ArtistCandidate.create("아이유"), 6L);
        other.updateNames(new CandidateNames("아이유", null, "XYZ"));
        given(candidateLocks.lock(List.of(5L))).willReturn(Map.of(5L, target));
        given(repository.findUnregisteredWithAppearances()).willReturn(List.of(target, other));

        assertThatThrownBy(() -> service.updateNames(5L, new CandidateNames("새밴드", "xyz", null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("다른 후보와 이름·영문명·별명이 겹칩니다")
                .hasMessageContaining("아이유");
    }

    @Test
    void 고친_이름이_등록된_아티스트와_겹치면_거부한다() {
        ArtistCandidate candidate = withId(ArtistCandidate.create("오타밴드"), 5L);
        given(candidateLocks.lock(List.of(5L))).willReturn(Map.of(5L, candidate));
        given(repository.findUnregisteredWithAppearances()).willReturn(List.of(candidate));
        given(artistAdminService.findDuplicates(any()))
                .willReturn(List.of(ArtistResponseDto.builder().name("잔나비").build()));

        assertThatThrownBy(() -> service.updateNames(5L, new CandidateNames("잔나비", null, null)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("이미 등록된 아티스트");
    }

    @Test
    void 등록_완료된_후보는_이름을_고칠_수_없다() {
        ArtistCandidate candidate = withId(ArtistCandidate.create("새밴드"), 5L);
        candidate.markRegistered(295L);
        given(candidateLocks.lock(List.of(5L))).willReturn(Map.of(5L, candidate));

        assertThatThrownBy(() -> service.updateNames(5L, new CandidateNames("다른이름", null, null)))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(candidate.getName()).isEqualTo("새밴드");
    }

    // ── 제외·복원 ─────────────────────────────────────────────────────────

    // 회귀: 잠그지 않고 읽어 고치면 같은 순간 끝난 등록 위에 옛 값(PENDING)을 다시 썼다
    @Test
    void 제외와_복원은_후보를_잠근_뒤_바꾼다() {
        ArtistCandidate candidate = withId(ArtistCandidate.create("새밴드"), 5L);
        given(candidateLocks.lock(List.of(5L))).willReturn(Map.of(5L, candidate));

        service.ignore(5L);
        assertThat(candidate.getStatus()).isEqualTo(CandidateStatus.IGNORED);

        service.restorePending(5L);
        assertThat(candidate.getStatus()).isEqualTo(CandidateStatus.PENDING);
        then(repository).should(never()).findById(any());
    }

    // ── 일괄 삭제·제외 ─────────────────────────────────────────────────────

    @Test
    void 일괄_삭제는_남아_있는_후보만_잠가_지우고_지운_수를_돌려준다() {
        ArtistCandidate first = ArtistCandidate.create("하나");
        ArtistCandidate second = ArtistCandidate.create("둘");
        // 3번은 이미 지워져 잠금 결과에 없다
        given(candidateLocks.lockExisting(List.of(1L, 2L, 3L))).willReturn(Map.of(1L, first, 2L, second));

        int deleted = service.deleteAll(List.of(1L, 2L, 3L, 2L));

        assertThat(deleted).isEqualTo(2);
        then(repository).should().deleteAll(argThat(
                (Iterable<ArtistCandidate> targets) -> {
                    List<ArtistCandidate> list = new ArrayList<>();
                    targets.forEach(list::add);
                    return list.size() == 2 && list.containsAll(List.of(first, second));
                }));
    }

    @Test
    void 일괄_제외는_중복을_뺀_id로_후보_상태인_것만_바꾸는_UPDATE를_한_번_실행한다() {
        given(repository.ignorePending(List.of(1L, 2L, 3L))).willReturn(1);

        int changed = service.ignoreAll(List.of(1L, 2L, 3L, 1L));

        assertThat(changed).isEqualTo(1);
        then(repository).should(never()).findAllById(any());
    }

    @Test
    void 일괄_작업에_고른_후보가_없으면_거부한다() {
        assertThatThrownBy(() -> service.deleteAll(List.of()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("선택한 후보가 없습니다");
        assertThatThrownBy(() -> service.ignoreAll(null))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void 일괄_작업은_최대_수를_넘으면_거부한다() {
        List<Long> tooMany = LongStream.rangeClosed(1, ArtistCandidateService.BULK_MAX + 1).boxed().toList();

        assertThatThrownBy(() -> service.ignoreAll(tooMany))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(String.valueOf(ArtistCandidateService.BULK_MAX));
        then(repository).should(never()).ignorePending(any());
    }

    private static ArtistCandidate withId(ArtistCandidate candidate, Long id) {
        ReflectionTestUtils.setField(candidate, "id", id);
        return candidate;
    }
}
