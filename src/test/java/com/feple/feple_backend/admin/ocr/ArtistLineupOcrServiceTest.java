package com.feple.feple_backend.admin.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.feple.feple_backend.admin.review.AdminReviewService;
import com.feple.feple_backend.admin.review.AdminReviewTarget;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistfestival.service.ArtistFestivalService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ArtistLineupOcrServiceTest {

    @Mock GeminiOcrClient geminiOcrClient;
    @Mock ArtistRepository artistRepository;
    @Mock ArtistFestivalService artistFestivalService;
    @Mock UnmatchedArtistSuggestionService suggestionService;
    @Mock AdminReviewService adminReviewService;

    @InjectMocks ArtistLineupOcrService ocrService;

    // ── matchArtist (parseArtistLineup 내부) ─────────────────────────────────

    // 인메모리 매칭이 이름 하나에서 조기 성립하면 nameEn/aliases stub이 안 쓰일 수 있어 lenient 처리
    private static Artist mockArtist(Long id, String name, String nameEn) {
        return mockArtist(id, name, nameEn, List.of());
    }

    private static Artist mockArtist(Long id, String name, String nameEn, List<String> aliases) {
        Artist artist = mock(Artist.class);
        lenient().when(artist.getId()).thenReturn(id);
        lenient().when(artist.getName()).thenReturn(name);
        lenient().when(artist.getNameEn()).thenReturn(nameEn);
        lenient().when(artist.getAliases()).thenReturn(aliases);
        return artist;
    }

    @Test
    void parseArtistLineup_정확히_일치하는_아티스트_있으면_ID_반환() throws Exception {
        Artist artist = mockArtist(10L, "아이유", null);
        given(geminiOcrClient.parseLineup(any(), any())).willReturn(new OcrParseResult<>(List.of(new LineupRawResult("아이유", 95, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results).hasSize(1);
        assertThat(results.get(0).artistId()).isEqualTo(10L);
        assertThat(results.get(0).matchedName()).isEqualTo("아이유");
    }

    @Test
    void parseArtistLineup_정확_매칭_없고_부분_매칭이_1개면_해당_아티스트_반환() throws Exception {
        // nameEn이 "IU"와 완전히 같지 않고 포함만 하므로 exact가 아닌 partial로만 매칭된다
        Artist artist = mockArtist(20L, "아이유", "IU (아이유)");
        given(geminiOcrClient.parseLineup(any(), any())).willReturn(new OcrParseResult<>(List.of(new LineupRawResult("IU", 80, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isEqualTo(20L);
    }

    @Test
    void parseArtistLineup_OCR값이_영문한글_조합이고_DB값이_단일이어도_매칭() throws Exception {
        // OCR이 "LOCO (로꼬)"처럼 DB에 저장된 단일 이름(로꼬/Loco)보다 긴 조합 문자열을
        // 반환하는 경우로, candidate.contains(name) 방향만 확인하면 매칭에 실패했었다
        Artist artist = mockArtist(30L, "로꼬", "Loco");
        given(geminiOcrClient.parseLineup(any(), any())).willReturn(new OcrParseResult<>(List.of(new LineupRawResult("LOCO (로꼬)", 100, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isEqualTo(30L);
    }

    @Test
    void parseArtistLineup_이름으로_못찾으면_별명으로_매칭() throws Exception {
        Artist artist = mockArtist(40L, "다른이름", "OtherName", List.of("로꼬"));
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult("로꼬", 90, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isEqualTo(40L);
    }

    @Test
    void parseArtistLineup_이름_부분일치가_별명_정확일치보다_우선() throws Exception {
        // 이름(한글/영문)을 별명보다 먼저 확인하므로, 이름은 부분일치일 뿐이어도
        // 다른 아티스트의 별명이 정확히 일치하는 것보다 우선해야 한다
        Artist matchedByName = mockArtist(50L, "에이스타", null);
        Artist matchedByAlias = mockArtist(51L, "다른아티스트", null, List.of("스타"));
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult("스타", 80, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(matchedByName, matchedByAlias));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isEqualTo(50L);
    }

    @Test
    void parseArtistLineup_이름에서_애매하면_별명에서_우연히_유일해도_미매칭_처리() throws Exception {
        // 이름 쪽에서 두 아티스트와 애매하게 겹치면, 별명 쪽에서 우연히 한 명으로만 좁혀지더라도
        // 그걸 정답으로 채택하면 안 된다 — 이름 단계의 "여러 명과 겹침" 자체가 이미 불확실하다는
        // 신호이므로 별명으로 넘어가지 않고 그대로 미매칭 처리해야 한다
        Artist byNameA = mockArtist(60L, "올스타", null);
        Artist byNameB = mockArtist(61L, "럭키스타", null);
        Artist byAliasOnly = mockArtist(62L, "다른아티스트", null, List.of("프로스타"));
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult("스타", 80, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(byNameA, byNameB, byAliasOnly));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isNull();
    }

    @Test
    void parseArtistLineup_부분_매칭이_복수면_artistId_null_반환() throws Exception {
        Artist a1 = mockArtist(1L, "아이유", "IU (아이유)");
        Artist a2 = mockArtist(2L, "IU Fan Club", null);
        given(geminiOcrClient.parseLineup(any(), any())).willReturn(new OcrParseResult<>(List.of(new LineupRawResult("IU", 70, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(a1, a2));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isNull();
        assertThat(results.get(0).matchedName()).isNull();
    }

    @Test
    void parseArtistLineup_매칭_없으면_artistId_null_반환() throws Exception {
        given(geminiOcrClient.parseLineup(any(), any())).willReturn(new OcrParseResult<>(List.of(new LineupRawResult("존재안함", 50, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of());

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isNull();
        assertThat(results.get(0).parsedName()).isEqualTo("존재안함");
    }

    @Test
    void parseArtistLineup_confidence가_null이면_0으로_처리() throws Exception {
        Artist artist = mockArtist(1L, "아이유", null);
        given(geminiOcrClient.parseLineup(any(), any())).willReturn(new OcrParseResult<>(List.of(new LineupRawResult("아이유", null, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).confidence()).isEqualTo(0);
    }

    @Test
    void parseArtistLineup_OCR_이름이_null이어도_NPE없이_미매칭_처리() throws Exception {
        // Gemini가 이름을 인식하지 못해 name=null을 반환하는 항목이 있어도 전체 요청이 죽으면 안 됨
        Artist artist = mockArtist(1L, "아이유", "IU");
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult(null, 40, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isNull();
    }

    @Test
    void parseArtistLineup_geminiOcrClient가_truncated_true면_그대로_전파() throws Exception {
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult("아이유", 95, null)), true));
        given(artistRepository.findAllWithAliases()).willReturn(List.of());

        OcrParseResult<ArtistLineupOcrResult> result = ocrService.parseArtistLineup(null, null);

        assertThat(result.truncated()).isTrue();
    }

    @Test
    void parseArtistLineup_OCR이_추출한_date가_결과에_그대로_반영() throws Exception {
        Artist artist = mockArtist(10L, "아이유", null);
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult("아이유", 95, "2026-08-01")), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(artist));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).date()).isEqualTo("2026-08-01");
    }

    @Test
    void parseArtistLineup_정규화후_정확_매칭이_복수면_임의로_고르지_않고_미매칭_처리() throws Exception {
        // 공백 정규화 때문에 서로 다른 두 아티스트가 우연히 같은 정규화 결과를 갖게 되는 경우
        // findFirst()로 아무나 골라 잘못 연결하지 않고 미매칭으로 남겨 관리자가 확인하게 해야 한다
        Artist a1 = mockArtist(1L, "다이나믹 듀오", null);
        Artist a2 = mockArtist(2L, "다이나믹듀오", null);
        given(geminiOcrClient.parseLineup(any(), any()))
                .willReturn(new OcrParseResult<>(List.of(new LineupRawResult("다이나믹듀오", 90, null)), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of(a1, a2));

        List<ArtistLineupOcrResult> results = ocrService.parseArtistLineup(null, null).entries();

        assertThat(results.get(0).artistId()).isNull();
    }

    @Test
    void parseArtistLineup_year파라미터가_geminiOcrClient에_그대로_전달() throws Exception {
        given(geminiOcrClient.parseLineup(any(), eq(2026)))
                .willReturn(new OcrParseResult<>(List.of(), false));
        given(artistRepository.findAllWithAliases()).willReturn(List.of());

        ocrService.parseArtistLineup(null, 2026);

        verify(geminiOcrClient).parseLineup(any(), eq(2026));
    }

    // ── applyArtistLineup ─────────────────────────────────────────────────────

    // applyArtistLineup은 아티스트마다 개별 조회/등록을 반복하지 않고 linkArtistsToFestival로
    // 일괄 위임한다(N+1 방지) — added/duplicates/errors 집계 자체는 linkArtistsToFestival의
    // 책임이라 여기서는 그 결과가 LineupApplyResult로 그대로 전달되는지만 검증한다.
    @Test
    void applyArtistLineup_linkArtistsToFestival에_아티스트ID_목록_그대로_위임() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), eq(List.of(10L, 20L)), anyMap()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(2, 0, 0));

        ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, null), new LineupOcrArtistEntry(20L, null)), null));

        verify(artistFestivalService).linkArtistsToFestival(eq(1L), eq(List.of(10L, 20L)), anyMap());
    }

    @Test
    void applyArtistLineup_날짜가_있는_항목은_artistId별_날짜_맵으로_전달() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), any(), any()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(2, 0, 0));

        ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, "2026-08-01"), new LineupOcrArtistEntry(20L, null)), null));

        verify(artistFestivalService).linkArtistsToFestival(
                eq(1L), eq(List.of(10L, 20L)), eq(Map.of(10L, List.of(LocalDate.of(2026, 8, 1)))));
        verify(adminReviewService).markNeedsReview(AdminReviewTarget.LINEUP, 1L, null);
    }

    @Test
    void applyArtistLineup_같은_아티스트가_여러_날짜에_나오면_모든_날짜를_전달() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), any(), any()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(1, 0, 0));

        LineupApplyResult result = ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, "2026-08-01"), new LineupOcrArtistEntry(10L, "2026-08-02")), null));

        verify(artistFestivalService).linkArtistsToFestival(
                eq(1L), eq(List.of(10L)),
                eq(Map.of(10L, List.of(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 2)))));
        assertThat(result.requested()).isEqualTo(1);
    }

    @Test
    void applyArtistLineup_날짜_형식이_잘못되면_무시하고_나머지는_그대로_진행() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), any(), any()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(1, 0, 0));

        ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, "잘못된날짜")), null));

        verify(artistFestivalService).linkArtistsToFestival(eq(1L), eq(List.of(10L)), eq(Map.of()));
    }

    @Test
    void applyArtistLineup_모두_중복이면_duplicates_카운트_그대로_전달() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), any(), any()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(0, 2, 0));

        LineupApplyResult result = ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, null), new LineupOcrArtistEntry(20L, null)), null));

        assertThat(result.added()).isEqualTo(0);
        assertThat(result.duplicates()).isEqualTo(2);
    }

    @Test
    void applyArtistLineup_일부_중복시_added와_duplicates_합계가_requested와_일치() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), any(), any()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(1, 1, 0));

        LineupApplyResult result = ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, null), new LineupOcrArtistEntry(20L, null)), null));

        assertThat(result.requested()).isEqualTo(2);
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.duplicates()).isEqualTo(1);
    }

    @Test
    void applyArtistLineup_존재하지_않는_아티스트는_failed로_집계() {
        given(artistFestivalService.linkArtistsToFestival(eq(1L), any(), any()))
                .willReturn(new ArtistFestivalService.LinkArtistsResult(1, 0, 1));

        LineupApplyResult result = ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L,
                List.of(new LineupOcrArtistEntry(10L, null), new LineupOcrArtistEntry(20L, null)), null));

        assertThat(result.requested()).isEqualTo(2);
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
    }

    @Test
    void applyArtistLineup_미매칭_이름은_suggestionService에_위임() {
        List<String> unmatched = List.of("신인가수");

        ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L, List.of(), unmatched));

        verify(suggestionService).saveAll(unmatched);
    }

    @Test
    void applyArtistLineup_unmatchedNames_null이면_suggestionService_호출_안됨() {
        ocrService.applyArtistLineup(new LineupOcrApplyRequestDto(1L, List.of(), null));

        verify(suggestionService, never()).saveAll(any());
        verifyNoInteractions(adminReviewService);
    }

    // ── getSuggestions / deleteSuggestion ────────────────────────────────────

    @Test
    void getSuggestions_suggestionService_getAll_위임() {
        given(suggestionService.getAll()).willReturn(List.of());

        ocrService.getSuggestions();

        verify(suggestionService).getAll();
    }

    @Test
    void deleteSuggestion_suggestionService_delete_위임() {
        ocrService.deleteSuggestion(42L);

        verify(suggestionService).delete(42L);
    }

    // ── geminiOcrClient 위임 메서드 ───────────────────────────────────────────

    @Test
    void isConfigured_geminiOcrClient_위임() {
        given(geminiOcrClient.isConfigured()).willReturn(true);

        assertThat(ocrService.isConfigured()).isTrue();
    }
}
