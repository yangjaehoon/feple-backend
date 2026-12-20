package com.feple.feple_backend.artist.song.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.feple.feple_backend.artist.song.dto.YoutubeVideoDto;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.net.URI;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Service
public class YoutubeSearchService {

    private static final String YOUTUBE_SEARCH_URL = "https://www.googleapis.com/youtube/v3/search";
    private static final String YOUTUBE_VIDEOS_URL = "https://www.googleapis.com/youtube/v3/videos";
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    // videos API가 한 번에 받는 ID 상한 — 몇 개를 담아도 할당량은 호출당 1씩만 든다
    private static final int MAX_VIDEO_IDS_PER_CALL = 50;
    private static final String QUOTA_EXCEEDED_REASON = "quotaExceeded";

    private final String apiKey;
    private final RestClient restClient;

    public YoutubeSearchService(RestClient.Builder restClientBuilder, YoutubeProperties youtubeProperties) {
        this.apiKey = youtubeProperties.apiKey();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        requestFactory.setReadTimeout(READ_TIMEOUT_MS);
        this.restClient = restClientBuilder.requestFactory(requestFactory).build();
    }

    /**
     * @param artistName 아티스트명 — Topic 채널 탐색에 사용
     * @param query      곡명 — Topic 채널 결과 필터링 or 키워드 검색에 사용
     */
    public List<YoutubeVideoDto> search(String artistName, String query) {
        log.debug("[YT] search called — artistName='{}', query='{}'", artistName, query);
        if (isApiKeyMissing()) return Collections.emptyList();

        try {
            // 1) 아티스트명으로 YouTube Music Topic 채널 탐색
            List<YoutubeVideoDto> viaTopicChannel = searchViaTopicChannel(artistName, query);
            if (viaTopicChannel != null) return viaTopicChannel;

            // 2) Topic 채널 없음 → 곡명만으로 검색 (아티스트명 붙이면 API 품질 저하)
            String keywordQuery = (query != null && !query.isBlank()) ? query : artistName;
            log.debug("[YT] No Topic channel — keyword fallback: '{}'", keywordQuery);
            return searchByKeyword(artistName, keywordQuery);
        } catch (Exception e) {
            // 요청 URI에 API 키가 쿼리파라미터로 포함돼 있어 e.getMessage()/스택트레이스 그대로 로깅하면
            // 키가 로그에 노출된다 — 예외 종류만 남긴다
            log.warn("[YT] search 실패 - artistName='{}', query='{}', 원인={}", artistName, query, e.getClass().getSimpleName());
            return Collections.emptyList();
        }
    }

    private boolean isApiKeyMissing() {
        if (apiKey != null && !apiKey.isBlank()) return false;
        // 빈 결과가 "검색 결과 없음"과 구분이 안 되므로 error로 남겨 눈에 띄게 함
        log.error("[YT] API key is blank — returning empty");
        return true;
    }

    // part/key 파라미터는 모든 YouTube Data API 요청에 공통이므로 한 곳에서만 조립한다.
    private UriComponentsBuilder apiRequest(String url) {
        return UriComponentsBuilder.fromUriString(url)
                .queryParam("part", "snippet")
                .queryParam("key", apiKey);
    }

    // Topic 채널이 있으면 해당 채널의 영상만 검색해 반환하고, 없으면 null을 반환해
    // 호출부가 키워드 검색으로 폴백하도록 한다.
    private List<YoutubeVideoDto> searchViaTopicChannel(String artistName, String query) {
        String topicChannelId = findTopicChannelId(artistName);
        if (topicChannelId == null) return null;

        log.debug("[YT] Topic channel found: {}", topicChannelId);
        List<YoutubeVideoDto> channelVideos = searchByChannel(topicChannelId);
        log.debug("[YT] Channel videos count: {}", channelVideos.size());
        return filterByQuery(channelVideos, query);
    }

    // query가 없으면 채널 영상 전체 반환, 있으면 제목에 포함되는 것만 — 필터링 결과가 없으면 전체로 폴백
    private List<YoutubeVideoDto> filterByQuery(List<YoutubeVideoDto> videos, String query) {
        if (query == null || query.isBlank()) return videos;
        String lower = query.toLowerCase();
        List<YoutubeVideoDto> filtered = videos.stream()
                .filter(v -> v.getTitle().toLowerCase().contains(lower))
                .toList();
        log.debug("[YT] Filtered by '{}': {} results", lower, filtered.size());
        return filtered.isEmpty() ? videos : filtered;
    }

    private String findTopicChannelId(String artistName) {
        String uri = apiRequest(YOUTUBE_SEARCH_URL)
                .queryParam("q", artistName)
                .queryParam("type", "channel")
                .queryParam("maxResults", "5")
                .toUriString();

        YoutubeSearchResponse response = restClient.get().uri(uri).retrieve()
                .body(YoutubeSearchResponse.class);

        if (response == null || response.items() == null) return null;

        response.items().forEach(item ->
                log.debug("[YT] channel candidate: id={}, title='{}'",
                        item.id() != null ? item.id().channelId() : "null",
                        item.snippet() != null ? item.snippet().channelTitle() : "null"));

        return response.items().stream()
                .filter(item -> item.id() != null && item.id().channelId() != null)
                .filter(item -> item.snippet() != null
                        && item.snippet().channelTitle() != null
                        && item.snippet().channelTitle().toLowerCase().contains("- topic"))
                .map(item -> item.id().channelId())
                .findFirst()
                .orElse(null);
    }

    private List<YoutubeVideoDto> searchByChannel(String channelId) {
        String uri = apiRequest(YOUTUBE_SEARCH_URL)
                .queryParam("channelId", channelId)
                .queryParam("type", "video")
                .queryParam("order", "date")
                .queryParam("maxResults", "50")
                .toUriString();

        YoutubeSearchResponse response = restClient.get().uri(uri).retrieve()
                .body(YoutubeSearchResponse.class);

        if (response == null || response.items() == null) return Collections.emptyList();

        return response.items().stream()
                .filter(item -> item.id() != null && item.id().videoId() != null)
                .map(this::toDto)
                .toList();
    }

    private List<YoutubeVideoDto> searchByKeyword(String artistName, String query) {
        String uri = apiRequest(YOUTUBE_SEARCH_URL)
                .queryParam("q", query)
                .queryParam("type", "video")
                .queryParam("maxResults", "25")
                .toUriString();

        YoutubeSearchResponse response = restClient.get().uri(uri).retrieve()
                .body(YoutubeSearchResponse.class);

        if (response == null || response.items() == null) return Collections.emptyList();

        List<YoutubeVideoDto> all = response.items().stream()
                .filter(item -> item.id() != null && item.id().videoId() != null)
                .map(this::toDto)
                .toList();

        return prioritizeByArtist(all, artistName, query);
    }

    // channelTitle 또는 영상 title에 아티스트명이 포함된 경우 우선 반환
    // (유통사 채널 업로드 시 channelTitle≠아티스트명이므로 title도 함께 확인)
    private List<YoutubeVideoDto> prioritizeByArtist(List<YoutubeVideoDto> all, String artistName, String query) {
        String lowerArtist = artistName.toLowerCase();
        List<YoutubeVideoDto> byArtist = all.stream()
                .filter(v -> v.getChannelTitle().toLowerCase().contains(lowerArtist)
                        || v.getTitle().toLowerCase().contains(lowerArtist))
                .toList();

        all.forEach(v -> log.debug("[YT] result: title='{}', channel='{}'", v.getTitle(), v.getChannelTitle()));
        log.debug("[YT] Keyword '{}': total={}, byArtist={}", query, all.size(), byArtist.size());
        return byArtist.isEmpty() ? all : byArtist;
    }

    private YoutubeVideoDto toDto(YoutubeItem item) {
        return YoutubeVideoDto.builder()
                .videoId(item.id().videoId())
                .title(HtmlUtils.htmlUnescape(item.snippet().title()))
                .channelTitle(HtmlUtils.htmlUnescape(item.snippet().channelTitle()))
                .thumbnailUrl(extractThumbnailUrl(item.snippet().thumbnails()))
                .build();
    }

    private String extractThumbnailUrl(Map<String, Object> thumbnails) {
        if (thumbnails == null) return null;
        for (String key : List.of("medium", "default", "high")) {
            var thumb = thumbnails.get(key);
            if (thumb instanceof Map<?, ?> m && m.get("url") instanceof String s) return s;
        }
        return null;
    }

    /**
     * 조회하지 못한 이유를 구분하지 않고 빈 값으로 돌려준다 — 곡 없이도 진행할 수 있는 노래 요청 승인용.
     * 트랜잭션 안에서 호출되므로 DB 커넥션을 오래 붙잡지 않도록 재시도하지 않는다.
     */
    public Optional<YoutubeVideoDto> fetchVideoByUrl(String videoUrlOrId) {
        if (isApiKeyMissing()) return Optional.empty();
        Optional<String> videoId = YoutubeVideoId.extract(videoUrlOrId);
        if (videoId.isEmpty()) {
            log.warn("[YT] fetchVideo: could not extract video ID from '{}'", videoUrlOrId);
            return Optional.empty();
        }
        try {
            return callVideosApi(List.of(videoId.get())).stream().findFirst();
        } catch (Exception e) {
            // API 키가 담긴 요청 URI가 예외 메시지에 포함될 수 있어 e.getMessage()는 로깅하지 않는다
            log.warn("[YT] fetchVideo 실패 - videoUrlOrId='{}', 원인={}", videoUrlOrId, e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * 여러 영상을 한 번에 조회한다(영상 ID → 정보). 삭제·비공개 영상은 결과에서 빠진다. YouTube에서 답을
     * 받지 못하면 사용자가 다음 행동을 정할 수 있도록 원인별 안내를 담은 InvalidRequestException을 던진다.
     */
    public Map<String, YoutubeVideoDto> fetchVideos(List<String> videoIds) {
        if (videoIds.isEmpty()) return Map.of();
        if (isApiKeyMissing()) {
            throw new InvalidRequestException("YouTube API 키가 설정되지 않아 영상을 조회할 수 없습니다. 서버 설정을 확인해주세요.");
        }
        Map<String, YoutubeVideoDto> videos = new HashMap<>();
        for (int from = 0; from < videoIds.size(); from += MAX_VIDEO_IDS_PER_CALL) {
            List<String> chunk = videoIds.subList(from, Math.min(from + MAX_VIDEO_IDS_PER_CALL, videoIds.size()));
            callVideosApiWithRetry(chunk).forEach(video -> videos.put(video.getVideoId(), video));
        }
        return videos;
    }

    // 순간적인 네트워크 오류와 YouTube 서버 오류(5xx)만 한 번 더 시도한다.
    private List<YoutubeVideoDto> callVideosApiWithRetry(List<String> videoIds) {
        try {
            return callVideosApi(videoIds);
        } catch (ResourceAccessException | HttpServerErrorException e) {
            log.warn("[YT] 영상 조회 재시도 - count={}, 원인={}", videoIds.size(), e.getClass().getSimpleName());
        } catch (RestClientException e) {
            throw toUserMessage(e);
        }
        try {
            return callVideosApi(videoIds);
        } catch (RestClientException e) {
            throw toUserMessage(e);
        }
    }

    // API 키가 담긴 요청 URI가 예외 메시지에 포함될 수 있어, 메시지·스택트레이스 대신 예외 종류만 로그에 남긴다.
    private static InvalidRequestException toUserMessage(RestClientException e) {
        log.warn("[YT] 영상 조회 실패 - 원인={}", e.getClass().getSimpleName());
        if (e instanceof HttpClientErrorException clientError) {
            boolean quotaExceeded = clientError.getResponseBodyAsString().contains(QUOTA_EXCEEDED_REASON);
            return new InvalidRequestException(quotaExceeded
                    ? "오늘 사용할 수 있는 YouTube 조회 한도를 모두 썼습니다. 한국 시간 오후 4~5시에 초기화된 뒤 다시 시도해주세요."
                    : "YouTube가 조회를 거절했습니다. 잠시 후에도 계속되면 API 키 설정을 확인해주세요.");
        }
        return new InvalidRequestException("YouTube가 응답하지 않습니다. 저장된 내용은 없으니 잠시 후 그대로 다시 시도해주세요.");
    }

    private List<YoutubeVideoDto> callVideosApi(List<String> videoIds) {
        URI uri = apiRequest(YOUTUBE_VIDEOS_URL)
                .queryParam("id", String.join(",", videoIds))
                .build().encode().toUri();
        YoutubeVideoListResponse response = restClient.get().uri(uri).retrieve()
                .body(YoutubeVideoListResponse.class);
        if (response == null || response.items() == null) return List.of();
        return response.items().stream().map(this::toDto).toList();
    }

    private YoutubeVideoDto toDto(YoutubeVideoItem item) {
        return YoutubeVideoDto.builder()
                .videoId(item.id())
                .title(HtmlUtils.htmlUnescape(item.snippet().title()))
                .channelTitle(HtmlUtils.htmlUnescape(item.snippet().channelTitle()))
                .thumbnailUrl(extractThumbnailUrl(item.snippet().thumbnails()))
                .build();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record YoutubeVideoListResponse(List<YoutubeVideoItem> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record YoutubeVideoItem(String id, YoutubeSnippet snippet) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record YoutubeSearchResponse(List<YoutubeItem> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record YoutubeItem(YoutubeItemId id, YoutubeSnippet snippet) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record YoutubeItemId(String videoId, String channelId) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record YoutubeSnippet(String title, String channelTitle, Map<String, Object> thumbnails) {}
}
