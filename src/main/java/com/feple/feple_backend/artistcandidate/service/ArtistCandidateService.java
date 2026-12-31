package com.feple.feple_backend.artistcandidate.service;

import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.event.ArtistDeletedEvent;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistcandidate.dto.CandidateDetailDto;
import com.feple.feple_backend.artistcandidate.dto.CandidateListQuery;
import com.feple.feple_backend.artistcandidate.dto.CandidateSummaryDto;
import com.feple.feple_backend.artistcandidate.entity.ArtistCandidate;
import com.feple.feple_backend.artistcandidate.entity.CandidateNames;
import com.feple.feple_backend.artistcandidate.repository.ArtistCandidateRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자의 후보 아티스트 목록·상세·정리. 정식 아티스트 등록은 {@link ArtistCandidateRegistrationService}가 맡는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistCandidateService {

    /** 일괄 입력 폼의 체크박스 문구 — 실패 안내에서 같은 이름으로 가리킨다 */
    public static final String SAVE_UNREGISTERED_LABEL = "등록되지 않은 아티스트는 후보로 저장";

    private static final String CANDIDATE = "후보 아티스트";

    /**
     * 일괄 삭제·제외 한 번에 고를 수 있는 최대 후보 수. 관리자 공통 상한(50건)으로는 후보를 한 번에 정리할 수
     * 없어(수십~백 명 단위로 쌓인다) 검수 일괄 변경과 같은 500건으로 둔다.
     */
    public static final int BULK_MAX = 500;

    /** 후보로 저장하지 않을 때 등록되지 않은 아티스트의 줄에 보여줄 실패 이유 */
    public static String unregisteredMessage(String name) {
        return "등록되지 않은 아티스트입니다. 먼저 아티스트를 등록하거나 \"" + SAVE_UNREGISTERED_LABEL
                + "\"를 선택해주세요: " + name;
    }

    // 출연 페스티벌 수가 많은 순, 같으면 최근에 나온 순, 그다음 이름순
    private static final Comparator<CandidateSummaryDto> DEFAULT_ORDER = Comparator
            .comparingInt(CandidateSummaryDto::festivalCount).reversed()
            .thenComparing(CandidateSummaryDto::latestPerformanceDate, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(CandidateSummaryDto::name);

    private final ArtistCandidateRepository repository;
    private final CandidateLocks candidateLocks;
    private final ArtistAdminService artistAdminService;

    /** 일괄 입력 저장 확인용 — 이 페스티벌에 남은 후보 출연 기록 수 */
    @Transactional(readOnly = true)
    public int countAppearancesInFestival(Long festivalId) {
        return Math.toIntExact(repository.countAppearancesInFestival(festivalId));
    }

    /**
     * 일괄 입력 한 번에 쓸 후보 저장기. 부르는 쪽 트랜잭션 안에서 페스티벌 행을 잠근 뒤 만든다.
     * 등록되지 않은 후보를 출연 기록과 함께 한 번만 읽어 둔다.
     */
    public CandidateAppearanceBatch startBatch(Festival festival) {
        return new CandidateAppearanceBatch(repository, festival, repository.findUnregisteredWithAppearances());
    }

    public List<CandidateSummaryDto> search(CandidateListQuery query) {
        return repository.findAllWithAppearances(query.status()).stream()
                .filter(candidate -> candidate.getFestivalCount() >= query.minCount())
                .filter(candidate -> matchesKeyword(candidate, query.keyword()))
                .map(CandidateSummaryDto::from)
                .sorted(DEFAULT_ORDER)
                .toList();
    }

    // 이름·영문명·별명의 일부로 찾는다. 대소문자·띄어쓰기는 무시한다.
    private static boolean matchesKeyword(ArtistCandidate candidate, String keyword) {
        if (keyword == null || keyword.isBlank()) return true;
        String normalized = normalize(keyword);
        return candidate.allNames().stream().anyMatch(name -> normalize(name).contains(normalized));
    }

    private static String normalize(String text) {
        return ArtistNameMatcher.normalize(text);
    }

    public CandidateDetailDto getDetail(Long id) {
        return CandidateDetailDto.from(loadWithAppearances(id));
    }

    /** 아티스트 등록 폼에 미리 채울 이름들 */
    public CandidateNames getNames(Long id) {
        ArtistCandidate candidate = EntityLoader.getOrThrow(repository::findById, id, CANDIDATE);
        candidate.requireNotRegistered();
        return new CandidateNames(candidate.getName(), candidate.getNameEn(), candidate.getAliases());
    }

    /** "후보 합치기"에서 고를 수 있는 다른 후보 — 등록 완료된 후보는 합칠 수 없다 */
    public List<CandidateSummaryDto> getMergeOptions(Long id) {
        return repository.findAllWithAppearances(null).stream()
                .filter(candidate -> !candidate.getId().equals(id) && !candidate.isRegistered())
                .map(CandidateSummaryDto::from)
                .sorted(Comparator.comparing(CandidateSummaryDto::name))
                .toList();
    }

    /**
     * 이름(대소문자·띄어쓰기 무시)은 후보마다 달라야 한다 — 같은 팀이면 합치기를 쓴다. 직접 추가({@link #create})와
     * 같은 이유로 다른 후보·등록된 아티스트와 이름·영문명·별명이 겹쳐도 거부한다. 등록·병합과 같은 순간 고쳐도
     * 옛 값으로 덮어쓰지 않게 잠근 뒤 고친다.
     */
    @Transactional
    public void updateNames(Long id, CandidateNames names) {
        ArtistCandidate candidate = lockOne(id);
        candidate.requireNotRegistered();
        String key = ArtistCandidate.keyOf(ArtistCandidate.requireName(names.name()));
        if (repository.existsByNameKeyAndIdNot(key, id)) {
            throw new InvalidRequestException("같은 이름의 후보가 이미 있습니다. 같은 팀이면 \"다른 후보 합치기\"를 이용해주세요: "
                    + names.name());
        }
        candidate.updateNames(names);
        requireNoNameOverlapWithOtherCandidates(candidate);
        requireNoSameNameArtist(candidate);
    }

    /**
     * 관리자가 후보를 직접 만든다(출연 기록 없이). 이후 일괄 입력에서 같은 이름이 나오면 이 후보에 기록이 쌓인다.
     * 이미 등록된 아티스트와 이름이 겹치면 일괄 입력이 그 아티스트로 연결해 후보에 기록이 쌓이지 않으므로 거부한다.
     */
    @Transactional
    public Long create(CandidateNames names) {
        ArtistCandidate candidate = ArtistCandidate.create(names.name());
        candidate.updateNames(names);
        if (repository.existsByNameKey(candidate.getNameKey())) {
            throw sameNameCandidateException(candidate.getName());
        }
        requireNoNameOverlapWithOtherCandidates(candidate);
        requireNoSameNameArtist(candidate);
        try {
            return repository.saveAndFlush(candidate).getId();
        } catch (DataIntegrityViolationException e) {
            // 확인한 직후 일괄 입력이 같은 이름의 후보를 만든 경우 — 유니크 키(name_key)가 막는다
            throw sameNameCandidateException(candidate.getName());
        }
    }

    /**
     * 일괄 입력은 이름을 등록되지 않은 후보들의 이름·영문명·별명과 비교해(hasName) 둘 이상 맞으면 그 줄을 거부한다.
     * 새 후보의 이름·영문명·별명이 다른 후보와 하나라도 겹치면 그 이름이 든 일괄 입력이 전부 실패하므로 막는다.
     * 대표 이름 키(name_key)는 등록 완료된 후보까지 포함해 유니크하므로 부르는 쪽에서 따로 본다.
     * 이름을 고치는 후보 자신은 비교에서 뺀다.
     */
    private void requireNoNameOverlapWithOtherCandidates(ArtistCandidate candidate) {
        repository.findUnregisteredWithAppearances().stream()
                .filter(existing -> candidate.getId() == null || !candidate.getId().equals(existing.getId()))
                .filter(existing -> candidate.allNames().stream().anyMatch(existing::hasName))
                .findFirst()
                .ifPresent(existing -> {
                    throw new InvalidRequestException("다른 후보와 이름·영문명·별명이 겹칩니다. 같은 팀이면 그 후보를 "
                            + "고치거나 합치기를 이용해주세요: " + existing.getName());
                });
    }

    private static InvalidRequestException sameNameCandidateException(String name) {
        return new InvalidRequestException("같은 이름의 후보가 이미 있습니다. 목록에서 찾아 이름을 고쳐주세요: " + name);
    }

    private void requireNoSameNameArtist(ArtistCandidate candidate) {
        List<ArtistResponseDto> artists = artistAdminService.findDuplicates(ArtistRequestDto.builder()
                .name(candidate.getName()).nameEn(candidate.getNameEn()).aliases(candidate.getAliases()).build());
        if (!artists.isEmpty()) {
            String artistNames = artists.stream().map(ArtistResponseDto::getName).collect(Collectors.joining(", "));
            throw new InvalidRequestException("이미 등록된 아티스트와 이름이 겹쳐 후보로 추가할 수 없습니다: " + artistNames);
        }
    }

    @Transactional
    public void deleteAppearance(Long id, Long appearanceId) {
        loadWithAppearances(id).removeAppearance(appearanceId);
    }

    /**
     * 후보를 지운다(출연 기록도 함께). 잘못 만들었거나 오타로 생긴 후보를 정리할 때 쓴다. 등록 완료된 후보를
     * 지워도 이미 라인업·타임테이블로 옮긴 공연은 그대로 남는다. 일괄 입력과 같은 순서로 잠근다.
     */
    @Transactional
    public void delete(Long id) {
        repository.delete(candidateLocks.lock(List.of(id)).get(id));
    }

    /**
     * 아티스트가 삭제되면 그 아티스트로 등록된 후보도 지운다(삭제와 같은 트랜잭션). 옮긴 라인업·타임테이블은
     * 아티스트와 함께 휴지통에 있다가 아티스트를 복구하면 그대로 돌아오므로 후보는 더 할 일이 없다.
     * 후보로 되돌리면 복구한 아티스트와 연결이 끊기고, 다시 등록해도 남아 있는 타임테이블과 겹쳐 옮겨지지 않는다.
     * 후보가 지워지면 그 이름은 다음 일괄 입력에서 새 후보로 모인다.
     */
    @EventListener
    @Transactional
    public void onArtistDeleted(ArtistDeletedEvent event) {
        repository.deleteAll(repository.findByRegisteredArtistId(event.artistId()));
    }

    /**
     * 고른 후보들을 출연 기록째 한꺼번에 지운다. 이미 지워진 후보는 건너뛰고, 지운 수를 돌려준다.
     * 하나씩 지울 때({@link #delete})와 같은 순서로 잠근다.
     */
    @Transactional
    public int deleteAll(Collection<Long> ids) {
        Collection<ArtistCandidate> locked = candidateLocks.lockExisting(requireBulkIds(ids)).values();
        repository.deleteAll(locked);
        return locked.size();
    }

    /**
     * 고른 후보들을 한꺼번에 제외한다. 후보(PENDING) 상태인 것만 바꾸고 등록 완료·이미 제외된·없는 후보는
     * 건너뛰며, 제외한 수를 돌려준다. 엔티티를 읽어 고치면 잠금 없이 읽은 옛 값 전체를 다시 써서 같은 순간 끝난
     * 등록·병합(CandidateLocks로 잠근다)을 덮어쓸 수 있으므로, 상태 조건을 건 UPDATE 한 번으로 바꾼다.
     */
    @Transactional
    public int ignoreAll(Collection<Long> ids) {
        return repository.ignorePending(requireBulkIds(ids));
    }

    private static List<Long> requireBulkIds(Collection<Long> ids) {
        List<Long> distinct = ids == null ? List.of() : ids.stream().distinct().toList();
        if (distinct.isEmpty()) {
            throw new InvalidRequestException("선택한 후보가 없습니다.");
        }
        if (distinct.size() > BULK_MAX) {
            throw new InvalidRequestException("한 번에 최대 " + BULK_MAX + "명까지 처리할 수 있습니다. 선택을 줄여 다시 시도해주세요.");
        }
        return distinct;
    }

    @Transactional
    public void ignore(Long id) {
        lockOne(id).ignore();
    }

    @Transactional
    public void restorePending(Long id) {
        lockOne(id).restorePending();
    }

    // 잠그지 않고 읽어 고치면, 같은 순간 끝난 등록·병합 위에 읽어 둔 옛 값 전체를 다시 쓴다(상태가 PENDING으로 돌아감)
    private ArtistCandidate lockOne(Long id) {
        return candidateLocks.lock(List.of(id)).get(id);
    }

    /**
     * 표기만 다른 같은 팀(source)을 target으로 합친다. source의 이름은 target의 별명으로, 출연 기록은 target에
     * 없는 것만 옮기고 source는 지운다. 일괄 입력과 같은 순서(페스티벌 → 후보)로 잠근다.
     */
    @Transactional
    public void merge(Long targetId, Long sourceId) {
        if (targetId.equals(sourceId)) {
            throw new InvalidRequestException("같은 후보끼리는 합칠 수 없습니다.");
        }
        Map<Long, ArtistCandidate> locked = candidateLocks.lock(List.of(targetId, sourceId));
        ArtistCandidate source = locked.get(sourceId);
        locked.get(targetId).absorb(source);
        repository.delete(source);
    }

    private ArtistCandidate loadWithAppearances(Long id) {
        return EntityLoader.getOrThrow(repository::findByIdWithAppearances, id, CANDIDATE);
    }
}
