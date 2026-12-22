package com.feple.feple_backend.artist.service;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.admin.support.AdminConstants;
import com.feple.feple_backend.admin.support.AdminPages;
import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.artist.dto.ArtistAdminListQuery;
import com.feple.feple_backend.artist.dto.ArtistDataGap;
import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.entity.ArtistUpdateFields;
import com.feple.feple_backend.artist.event.ArtistDeletedEvent;
import com.feple.feple_backend.artist.event.ArtistDirectoryChangedEvent;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artist.song.repository.SongRepository;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.artistfollow.repository.ArtistFollowRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.JpqlLikeEscaper;
import com.feple.feple_backend.global.PageSize;
import com.feple.feple_backend.global.QueryResultMapper;
import com.feple.feple_backend.global.cache.EvictArtistCaches;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.timetable.service.TimetableSyncService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class ArtistServiceImpl implements ArtistService, ArtistAdminService {

    private static final int ADMIN_PAGE_SIZE = 30;

    // artist_aliases.alias 컬럼 길이(VARCHAR(200))와 일치 — 콤마 없는 단일 별명이 DTO 전체 길이
    // 제한(500자)은 통과하고도 컬럼 길이를 넘어 저장 시 truncation 오류가 나는 것을 막는다
    private static final int ALIAS_MAX_LENGTH = 200;

    private final ArtistRepository artistRepository;
    private final ArtistFollowRepository artistFollowRepository;
    private final ArtistFestivalRepository artistFestivalRepository;
    private final FileStorageService fileStorageService;
    private final SongRepository songRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TimetableSyncService timetableSyncService;
    private final AdminReviewService adminReviewService;

    private ArtistResponseDto toDto(Artist artist) {
        return ArtistResponseDto.from(artist, fileStorageService.buildUrl(artist.getProfileImageKey()));
    }

    @Override
    @Transactional
    @EvictArtistCaches
    public Long createArtist(ArtistRequestDto dto) {
        Artist artist = Artist.builder()
                .name(dto.getName())
                .nameEn(dto.getNameEn())
                .aliases(parseAndValidateAliases(dto.getAliases()))
                .genres(dto.getGenres())
                .profileImageKey(dto.getProfileImageKey())
                .build();
        Long id = artistRepository.save(artist).getId();
        eventPublisher.publishEvent(new ArtistDirectoryChangedEvent());
        return id;
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable("allArtistsSortedByName")
    public List<ArtistResponseDto> getAllArtistsSortedByName() {
        return artistRepository.findAllByDeletedAtIsNull(Sort.by(Sort.Direction.ASC, "name")).stream()
                .map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> getArtistsForExport() {
        Sort byName = Sort.by(Sort.Direction.ASC, "name");
        return artistRepository.findAllByDeletedAtIsNull(PageRequest.of(0, PageSize.MAX_EXPORT_ROWS, byName))
                .stream().map(this::toDto).toList();
    }

    @Override
    public String uploadProfile(MultipartFile file, String artistName) throws IOException {
        return fileStorageService.storeArtistProfile(file, artistName);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> getFollowedArtists(Long userId) {
        return artistFollowRepository.findByUserId(userId, PageRequest.of(0, PageSize.MY_ACTIVITIES)).stream()
                .map(follow -> toDto(follow.getArtist()))
                .toList();
    }

    @Override
    @Cacheable("artistRanking")
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> getArtistRanking() {
        return artistRepository.findAllByDeletedAtIsNull(PageRequest.of(0, PageSize.ARTIST_RANKING,
                        Sort.by(Sort.Direction.DESC, "weeklyScore").and(Sort.by(Sort.Direction.ASC, "id"))))
                .stream()
                .map(this::toDto)
                .toList();
    }

    // 아티스트 테이블이 수백 행 규모라 LIKE 풀스캔으로도 충분히 빠름 — FULLTEXT(ngram)로
    // 전환했다가 innodb_ft_min_token_size(3)/ngram_token_size(2) 설정 불일치로 실제
    // 존재하는 영문 부분 문자열도 비결정적으로 못 찾는 회귀가 발생해 되돌림.
    @Override
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> searchArtists(String keyword) {
        if (!hasSearchKeyword(keyword)) return List.of();
        List<Artist> artists = artistRepository.findByNameOrNameEnContainingIgnoreCase(JpqlLikeEscaper.escape(keyword.trim()));
        return artists.stream()
                .map(this::toDto)
                .toList();
    }

    private static boolean hasSearchKeyword(String keyword) {
        return keyword != null && !keyword.isBlank();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ArtistResponseDto> getAdminArtistList(ArtistAdminListQuery query) {
        boolean songSort   = AdminArtistSort.from(query.sort()).requiresInMemorySort();
        boolean hasKeyword = hasSearchKeyword(query.keyword());

        return (hasKeyword || songSort || query.gap() != null)
                ? getAdminArtistListInMemory(query)
                : getAdminArtistListFromDb(query);
    }

    // 키워드 검색·곡수 정렬·누락 정보 필터는 인메모리 처리 후 PageImpl로 슬라이싱
    private Page<ArtistResponseDto> getAdminArtistListInMemory(ArtistAdminListQuery query) {
        Map<Long, Integer> songCountMap = buildSongCountMap();
        List<Artist> artists = findForInMemoryList(query);
        if (query.genre() != null) {
            artists = artists.stream().filter(a -> a.getGenres().contains(query.genre())).toList();
        }
        if (query.gap() != null) {
            artists = artists.stream().filter(gapFilter(query.gap(), songCountMap)).toList();
        }
        List<ArtistResponseDto> dtos = artists.stream()
                .map(a -> toAdminDto(a, songCountMap))
                .collect(Collectors.toCollection(ArrayList::new));
        Comparator<ArtistResponseDto> comparator = AdminArtistSort.from(query.sort()).inMemoryComparator();
        if (comparator != null) {
            dtos.sort(comparator);
        }
        // 누락 정보를 채우면 그 아티스트가 필터에서 빠져 보던 페이지가 없어질 수 있어, 범위를 넘으면 마지막 페이지를 준다
        return AdminPages.slice(dtos, query.page(), ADMIN_PAGE_SIZE);
    }

    private List<Artist> findForInMemoryList(ArtistAdminListQuery query) {
        if (hasSearchKeyword(query.keyword())) {
            return artistRepository.findByNameOrNameEnContainingIgnoreCase(JpqlLikeEscaper.escape(query.keyword().trim()));
        }
        Sort dbSort = AdminArtistSort.from(query.sort()).dbSort();
        return dbSort != null ? artistRepository.findAllByDeletedAtIsNull(dbSort) : artistRepository.findAllByDeletedAtIsNull();
    }

    private Predicate<Artist> gapFilter(ArtistDataGap gap, Map<Long, Integer> songCountMap) {
        return switch (gap) {
            case NO_IMAGE -> artist -> fileStorageService.resolveProfileImageUrl(artist.getProfileImageKey()) == null;
            case NO_SONGS -> artist -> songCountMap.getOrDefault(artist.getId(), 0) == 0;
            case NO_SETLIST -> idFilter(artistFestivalRepository.findArtistIdsWithoutSetlist());
            case NEEDS_REVIEW -> idFilter(adminReviewService.findTargetIdsNeedingReview(AdminReviewTarget.ARTIST));
        };
    }

    private static Predicate<Artist> idFilter(Set<Long> artistIds) {
        return artist -> artistIds.contains(artist.getId());
    }

    // DB 페이지네이션 없이 이미 메모리에 올라온 전체 목록을 ADMIN_PAGE_SIZE 단위로 잘라 Page로 감싼다.
    // 일반 케이스: DB 레벨 페이지네이션
    private Page<ArtistResponseDto> getAdminArtistListFromDb(ArtistAdminListQuery query) {
        PageRequest pageable = PageRequest.of(query.page(), ADMIN_PAGE_SIZE, AdminArtistSort.from(query.sort()).dbSort());
        Page<Artist> artistPage = (query.genre() != null)
                ? artistRepository.findByGenre(query.genre(), pageable)
                : artistRepository.findAllByDeletedAtIsNull(pageable);
        List<Long> artistIds = artistPage.getContent().stream().map(Artist::getId).toList();
        Map<Long, Integer> songCountMap = buildSongCountMapForIds(artistIds);
        return artistPage.map(a -> toAdminDto(a, songCountMap));
    }

    private ArtistResponseDto toAdminDto(Artist artist, Map<Long, Integer> songCountMap) {
        return ArtistResponseDto.from(artist,
                fileStorageService.buildUrl(artist.getProfileImageKey()),
                songCountMap.getOrDefault(artist.getId(), 0));
    }

    private Map<Long, Integer> buildSongCountMap() {
        return QueryResultMapper.toIntMap(songRepository.countGroupedByArtist());
    }

    private Map<Long, Integer> buildSongCountMapForIds(List<Long> artistIds) {
        if (artistIds.isEmpty()) return Map.of();
        return QueryResultMapper.toIntMap(songRepository.countGroupedByArtistIds(artistIds));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "artistDetail", key = "#id")
    public ArtistResponseDto getArtistById(Long id) {
        Artist artist = EntityLoader.getOrThrow(artistRepository::findByIdAndDeletedAtIsNull, id, "아티스트");
        return toDto(artist);
    }

    @Override
    @Transactional(readOnly = true)
    public ArtistRequestDto getArtistForEdit(Long id) {
        Artist artist = EntityLoader.getOrThrow(artistRepository::findById, id, "아티스트");
        return ArtistRequestDto.builder()
                .id(artist.getId())
                .name(artist.getName())
                .nameEn(artist.getNameEn())
                .aliases(artist.getAliasesDisplay())
                .genres(new ArrayList<>(artist.getGenres()))
                .profileImageKey(fileStorageService.buildUrl(artist.getProfileImageKey()))
                .followerCount(artist.getFollowerCount())
                .build();
    }

    // 후보 아티스트를 기존 아티스트에 병합할 때, 후보가 입력됐던 표기로도 다음부터 찾을 수 있게 한다
    @Override
    @Transactional
    @EvictArtistCaches
    @CacheEvict(value = "artistDetail", key = "#id")
    public void addAliases(Long id, List<String> names) {
        Artist artist = EntityLoader.getOrThrow(artistRepository::findById, id, "아티스트");
        // 별명은 수정 폼에서 쉼표로 이어 보여주고 저장할 때 다시 쉼표로 나눈다. 쉼표가 든 이름을 별명으로 넣으면
        // 다음에 아티스트를 수정할 때 두 개로 쪼개지므로 넣지 않는다.
        List<String> aliases = names.stream().map(String::strip)
                .filter(name -> !name.isEmpty() && !name.contains(",")).toList();
        aliases.stream().filter(alias -> alias.length() > ALIAS_MAX_LENGTH).findFirst().ifPresent(alias -> {
            throw new InvalidRequestException("별명은 각 항목당 " + ALIAS_MAX_LENGTH + "자 이하여야 합니다.");
        });
        artist.addMissingAliases(aliases);
        eventPublisher.publishEvent(new ArtistDirectoryChangedEvent());
    }

    @Override
    @Transactional
    @EvictArtistCaches
    @CacheEvict(value = "artistDetail", key = "#id")
    public void updateArtist(Long id, ArtistRequestDto dto) {
        Artist artist = EntityLoader.getOrThrow(artistRepository::findById, id, "아티스트");
        String oldName = artist.getName();
        artist.update(new ArtistUpdateFields(dto.getName(), dto.getNameEn(), dto.getGenres(), parseAndValidateAliases(dto.getAliases())));
        if (dto.getProfileImageKey() != null) {
            replaceProfileImage(artist, dto.getProfileImageKey());
        }
        syncArtistNameToTimetables(id, oldName, dto.getName());
        eventPublisher.publishEvent(new ArtistDirectoryChangedEvent());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> findDuplicates(ArtistRequestDto dto) {
        Set<String> names = Stream.concat(
                        Stream.of(dto.getName(), dto.getNameEn()), parseAndValidateAliases(dto.getAliases()).stream())
                .map(ArtistNameMatcher::normalize)
                .filter(name -> !name.isEmpty())
                .collect(Collectors.toSet());
        return artistRepository.findAllWithAliases().stream()
                .filter(artist -> ArtistNameMatcher.hasAnyName(artist, names))
                .map(this::toDto)
                .toList();
    }

    // 타임테이블 항목은 artist(FK) 연결 없이 이름을 문자열로만 저장하는 경우가 있어,
    // 개명해도 자동 반영되지 않는다 (자세한 이유는 TimetableSyncService.syncArtistName 참고).
    // 이 아티스트가 참여 중인 모든 페스티벌의 타임테이블에 새 이름을 동기화한다.
    private void syncArtistNameToTimetables(Long artistId, String oldName, String newName) {
        if (oldName.equals(newName)) return;
        artistFestivalRepository.findByArtistIdOrderByFestivalStartDateAsc(artistId).stream()
                .map(ArtistFestival::getFestivalId)
                .distinct()
                .forEach(festivalId -> timetableSyncService.syncArtistName(festivalId, oldName, newName));
    }

    // 기존 프로필 이미지를 새 이미지로 교체하고, 교체 전 이미지가 있었다면 커밋 후 삭제한다.
    private void replaceProfileImage(Artist artist, String newImageKey) {
        String oldKey = artist.getProfileImageKey();
        artist.updateProfileImage(newImageKey);
        if (oldKey != null) {
            fileStorageService.deleteFileAfterCommit(oldKey);
        }
    }

    @Override
    @Cacheable(value = "topArtists", key = "#limit")
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> getTopArtists(int limit) {
        return artistRepository.findAllByDeletedAtIsNull(PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "followerCount")))
                .getContent().stream().map(this::toDto).toList();
    }

    @Override
    @Transactional
    @EvictArtistCaches
    @CacheEvict(value = "artistDetail", key = "#id")
    public void updateArtistPhoto(Long id, String imageKey) {
        Artist artist = EntityLoader.getOrThrow(artistRepository::findById, id, "아티스트");
        replaceProfileImage(artist, imageKey);
    }

    @Override
    @Transactional
    @EvictArtistCaches
    @CacheEvict(value = "artistDetail", key = "#id")
    public void deleteArtist(Long id) {
        // 소프트 삭제 — 라인업·팔로우·곡 등 연관 데이터는 그대로 두고 목록·검색에서만 제외한다.
        // 물리적으로 row가 남아있어 기존 FK 참조(게시글·타임테이블 등)도 깨지지 않고,
        // 관리자가 휴지통에서 그대로 복구할 수 있다.
        Artist artist = EntityLoader.getOrThrow(artistRepository::findByIdAndDeletedAtIsNull, id, "아티스트");
        artist.softDelete();
        eventPublisher.publishEvent(new ArtistDeletedEvent(id));
        eventPublisher.publishEvent(new ArtistDirectoryChangedEvent());
    }

    @Override
    @Transactional
    @EvictArtistCaches
    @CacheEvict(value = "artistDetail", key = "#id")
    public void restoreArtist(Long id) {
        artistRepository.restoreById(id);
        eventPublisher.publishEvent(new ArtistDirectoryChangedEvent());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> getDeletedArtists() {
        return artistRepository.findSoftDeleted(AdminConstants.DELETED_ENTITIES_LIMIT).stream().map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtistResponseDto> getRelatedArtists(Long artistId, int limit) {
        List<Long> festivalIds = artistFestivalRepository
                .findByArtistIdOrderByFestivalStartDateAsc(artistId)
                .stream()
                .map(ArtistFestival::getFestivalId)
                .toList();
        if (festivalIds.isEmpty()) return List.of();

        Map<Long, Long> coAppearanceCount = computeCoAppearanceCounts(artistId, festivalIds);
        if (coAppearanceCount.isEmpty()) return List.of();

        return topRelatedArtists(coAppearanceCount, limit);
    }

    // 같은 페스티벌에 출연한 다른 아티스트의 공동 출연 횟수 집계
    private Map<Long, Long> computeCoAppearanceCounts(Long artistId, List<Long> festivalIds) {
        return artistFestivalRepository
                .findByFestivalIdInWithArtist(festivalIds)
                .stream()
                .filter(af -> !af.getArtistId().equals(artistId))
                .collect(Collectors.groupingBy(ArtistFestival::getArtistId, Collectors.counting()));
    }

    // 삭제된 아티스트를 먼저 걸러낸 뒤 상위 limit개를 뽑아야 한다 — 순서가 반대면
    // (상위 limit개를 먼저 뽑고 그중 삭제된 것을 제외하면) 삭제된 아티스트가
    // 상위권을 차지했을 때 최종 결과가 limit보다 적게 나온다.
    private List<ArtistResponseDto> topRelatedArtists(Map<Long, Long> coAppearanceCount, int limit) {
        Map<Long, Artist> artistMap = artistRepository.findAllById(coAppearanceCount.keySet()).stream()
                .filter(a -> !a.isDeleted())
                .collect(Collectors.toMap(Artist::getId, a -> a));

        return coAppearanceCount.entrySet().stream()
                .filter(e -> artistMap.containsKey(e.getKey()))
                .sorted(Map.Entry.<Long, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .map(e -> artistMap.get(e.getKey()))
                .map(this::toDto)
                .toList();
    }

    @Override
    public long getTotalCount() {
        return artistRepository.countByDeletedAtIsNull();
    }

    // 파싱과 동시에 컬럼 길이 제약을 검증한다 — 별도 검증 단계를 두지 않고 여기서 겸하는 이유는
    // 파싱 직후에만 원본 개별 항목 문자열에 접근할 수 있기 때문이다.
    private List<String> parseAndValidateAliases(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        List<String> aliases = Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        aliases.stream().filter(alias -> alias.length() > ALIAS_MAX_LENGTH).findFirst().ifPresent(alias -> {
            throw new InvalidRequestException("별명은 각 항목당 " + ALIAS_MAX_LENGTH + "자 이하여야 합니다.");
        });
        return aliases;
    }
}
