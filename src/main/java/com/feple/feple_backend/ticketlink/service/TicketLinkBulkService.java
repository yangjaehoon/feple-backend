package com.feple.feple_backend.ticketlink.service;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Row;
import com.feple.feple_backend.global.bulk.CsvLine;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.ticketlink.entity.FestivalTicketLink;
import com.feple.feple_backend.ticketlink.repository.FestivalTicketLinkRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 예매 링크 한 번에 입력. 한 줄에 "이름, URL"(이름은 생략 가능)이다. URL에 쉼표가 들어 있어도 되도록 칸을 나누지
 * 않고, 줄에서 처음 나오는 http:// 또는 https:// 앞을 이름, 그 뒤를 URL로 읽는다.
 */
@Service
@RequiredArgsConstructor
public class TicketLinkBulkService {

    public static final int MAX_LINES = 200;
    static final int LABEL_MAX_LENGTH = 100;
    static final int URL_MAX_LENGTH = 500;
    static final String DUPLICATE = "이미 등록된 링크입니다.";
    private static final List<String> URL_PREFIXES = List.of("http://", "https://");
    private static final String HEADER_LABEL = "이름";
    private static final char QUOTE = '"';

    private final FestivalRepository festivalRepository;
    private final FestivalTicketLinkRepository ticketLinkRepository;

    // 한 줄을 해석한 링크. label은 비어 있으면 null이다.
    record Draft(String label, String url) {}

    /**
     * 페스티벌 행을 잠가 같은 내용이 두 번 제출돼도 뒤 요청은 앞 요청이 저장한 링크를 보고 건너뛴다.
     * 같은 URL은 한 번만 넣는다(이미 등록된 링크·같은 입력의 앞줄 모두, 비교 기준은 TicketLinkUrl).
     */
    @Transactional
    public BulkResult addLinks(Long festivalId, String text) {
        List<CsvLine> lines = CsvLine.parse(text, MAX_LINES);
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌");
        if (festival.isDeleted()) {
            throw new InvalidRequestException("휴지통에 있는 페스티벌에는 예매 링크를 추가할 수 없습니다.");
        }
        Set<String> urls = ticketLinkRepository.findByFestivalId(festivalId).stream()
                .map(link -> TicketLinkUrl.key(link.getUrl())).collect(Collectors.toCollection(HashSet::new));
        List<Row> rows = lines.stream().filter(line -> !isHeader(line.raw()))
                .map(line -> toRow(festival, line.raw(), urls)).toList();
        return new BulkResult(rows);
    }

    private Row toRow(Festival festival, String raw, Set<String> urls) {
        try {
            Draft draft = parse(raw);
            if (!urls.add(TicketLinkUrl.key(draft.url()))) {
                return Row.skipped(raw, DUPLICATE);
            }
            ticketLinkRepository.save(FestivalTicketLink.builder()
                    .festival(festival).label(draft.label()).url(draft.url()).build());
            return Row.added(raw, "추가: " + (draft.label() != null ? draft.label() + " · " : "") + draft.url());
        } catch (InvalidRequestException e) {
            return Row.failed(raw, e.getMessage());
        }
    }

    static Draft parse(String raw) {
        int start = urlStart(raw);
        if (start < 0) {
            throw new InvalidRequestException("URL을 찾지 못했습니다. \"이름, https://...\" 형식으로 입력해주세요.");
        }
        // CSV에서 URL을 큰따옴표로 감쌌으면 여는 따옴표는 URL 바로 앞, 닫는 따옴표는 끝에 있다
        boolean quotedUrl = start > 0 && raw.charAt(start - 1) == QUOTE;
        // 스프레드시트에서 내보낸 CSV는 빈 칸 몫의 쉼표가 줄 끝에 붙는다
        String url = stripTrailingCommas(raw.substring(start).strip());
        if (quotedUrl && url.endsWith(String.valueOf(QUOTE))) url = url.substring(0, url.length() - 1);
        if (isSchemeOnly(url)) {
            throw new InvalidRequestException("URL이 잘렸습니다. 주소 전체를 입력해주세요.");
        }
        if (url.chars().anyMatch(Character::isWhitespace)) {
            throw new InvalidRequestException("URL에 공백이 있습니다. 한 줄에 링크 하나만 입력해주세요.");
        }
        if (url.length() > URL_MAX_LENGTH) {
            throw new InvalidRequestException("URL은 " + URL_MAX_LENGTH + "자 이하로 입력해주세요.");
        }
        String label = unquote(stripTrailingDelimiter(raw.substring(0, quotedUrl ? start - 1 : start).strip()));
        if (label.length() > LABEL_MAX_LENGTH) {
            throw new InvalidRequestException("링크 이름은 " + LABEL_MAX_LENGTH + "자 이하로 입력해주세요.");
        }
        return new Draft(label.isEmpty() ? null : label, url);
    }

    // 대소문자 구분 없이 가장 먼저 나오는 http:// 또는 https://. 소문자로 바꾼 사본에서 찾으면 글자 수가 바뀌는
    // 문자(İ 등)가 앞에 있을 때 위치가 어긋나므로 원래 줄에서 직접 비교한다.
    private static int urlStart(String raw) {
        for (int i = 0; i < raw.length(); i++) {
            for (String prefix : URL_PREFIXES) {
                if (raw.regionMatches(true, i, prefix, 0, prefix.length())) return i;
            }
        }
        return -1;
    }

    // "https://"처럼 주소 없이 앞부분만 있는지(단건 추가 폼의 ^https?://.+ 규칙과 같다)
    private static boolean isSchemeOnly(String url) {
        return URL_PREFIXES.stream().anyMatch(url::equalsIgnoreCase);
    }

    private static String stripTrailingCommas(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == ',' || Character.isWhitespace(text.charAt(end - 1)))) end--;
        return text.substring(0, end);
    }

    private static boolean isHeader(String raw) {
        return urlStart(raw) < 0 && raw.strip().startsWith(HEADER_LABEL);
    }

    private static String stripTrailingDelimiter(String text) {
        return text.endsWith(",") ? text.substring(0, text.length() - 1).strip() : text;
    }

    // CSV에서 큰따옴표로 감싼 값(값 안의 큰따옴표는 두 번 쓴다)
    private static String unquote(String text) {
        if (text.length() >= 2 && text.charAt(0) == QUOTE && text.charAt(text.length() - 1) == QUOTE) {
            return text.substring(1, text.length() - 1).replace("\"\"", "\"").strip();
        }
        return text;
    }
}
