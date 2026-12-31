package com.feple.feple_backend.search.service;

import com.feple.feple_backend.artist.service.ArtistService;
import com.feple.feple_backend.festival.service.FestivalService;
import com.feple.feple_backend.post.service.PostSearchService;
import com.feple.feple_backend.search.dto.SearchResultDto;
import com.feple.feple_backend.search.dto.SuggestionDto;
import com.feple.feple_backend.search.entity.SearchLog;
import com.feple.feple_backend.search.repository.SearchLogRepository;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SearchService {

    private final ArtistService artistService;
    private final FestivalService festivalService;
    private final PostSearchService postSearchService;
    private final SearchLogRepository searchLogRepository;

    private static final int MAX_RESULTS = 10;
    private static final int MAX_SUGGESTIONS = 5;

    /**
     * @param viewerId 검색한 사용자(비로그인 게스트면 null). 게시글 결과에서 이 사용자가 차단한
     *                 작성자의 글을 빼는 데 쓴다. 게스트 검색어는 집계용 로그(search_log)에 남기지
     *                 않는다 — 관리자 대시보드의 '인기 검색어' 지표가 봇·심사자 트래픽으로
     *                 오염되지 않게 하고, 인증 없는 쓰기 경로를 만들지 않기 위해서다.
     */
    public SearchResultDto search(String keyword, Long viewerId) {
        if (keyword == null || keyword.isBlank()) {
            return new SearchResultDto(List.of(), List.of(), List.of());
        }
        String kw = keyword.trim();
        if (viewerId != null) {
            searchLogRepository.save(SearchLog.of(kw));
        }
        return new SearchResultDto(
                artistService.searchArtists(kw).stream().limit(MAX_RESULTS).toList(),
                festivalService.searchFestivals(kw).stream().limit(MAX_RESULTS).toList(),
                postSearchService.searchPosts(kw, null, viewerId).stream().limit(MAX_RESULTS).toList()
        );
    }

    public List<SuggestionDto> getSuggestions(String keyword) {
        if (keyword == null || keyword.isBlank()) return List.of();
        String kw = keyword.trim();
        Stream<SuggestionDto> artists = artistService.searchArtists(kw).stream()
                .limit(MAX_SUGGESTIONS)
                .map(a -> new SuggestionDto(a.getId(), a.getName(), a.getNameEn() != null ? a.getNameEn() : "", "artist", a.getProfileImageUrl()));
        Stream<SuggestionDto> festivals = festivalService.searchFestivals(kw).stream()
                .limit(MAX_SUGGESTIONS)
                .map(f -> new SuggestionDto(f.getId(), f.getTitle(), f.getTitleEn() != null ? f.getTitleEn() : "", "festival", f.getPosterUrl()));
        return Stream.concat(artists, festivals).toList();
    }
}
