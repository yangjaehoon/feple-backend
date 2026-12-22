package com.feple.feple_backend.global.bulk;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;

/**
 * 붙여 넣은 텍스트의 한 줄. 스프레드시트에서 복사하면 탭, CSV면 쉼표로 나뉘므로 둘 다 받는다.
 * 쉼표가 들어간 값은 큰따옴표로 감싼다(값 안의 큰따옴표는 두 번 쓴다).
 */
public record CsvLine(String raw, List<String> fields) {

    private static final char QUOTE = '"';

    public CsvLine {
        fields = List.copyOf(fields);
    }

    // 줄 앞의 탭은 "첫 칸이 비었다"는 뜻이므로 줄 전체의 공백은 다듬지 않는다(값은 split에서 다듬는다).
    /** 빈 줄은 건너뛴다. maxLines를 넘으면 한 트랜잭션이 너무 커지지 않도록 거부한다. */
    public static List<CsvLine> parse(String text, int maxLines) {
        return nonBlankLines(text, maxLines).stream()
                .map(line -> new CsvLine(line, split(line)))
                .toList();
    }

    private static List<String> nonBlankLines(String text, int maxLines) {
        List<String> lines = text == null ? List.of()
                : text.lines().filter(line -> !line.isBlank()).toList();
        if (lines.isEmpty()) {
            throw new InvalidRequestException("입력한 내용이 없습니다.");
        }
        if (lines.size() > maxLines) {
            throw new InvalidRequestException("한 번에 최대 " + maxLines + "줄까지 입력할 수 있습니다. 나눠서 입력해주세요.");
        }
        return lines;
    }

    /**
     * 값들을 다시 한 줄로 쓴다(parse가 같은 값으로 읽도록 쉼표·큰따옴표가 든 값은 큰따옴표로 감싼다).
     * 실패한 줄을 입력칸에 다시 채울 때 쓴다.
     */
    public static String format(String... values) {
        List<String> quoted = new ArrayList<>();
        for (String value : values) {
            boolean needsQuote = value.indexOf(',') >= 0 || value.indexOf('\t') >= 0 || value.indexOf(QUOTE) >= 0;
            quoted.add(needsQuote ? QUOTE + value.replace("\"", "\"\"") + QUOTE : value);
        }
        return String.join(", ", quoted);
    }

    /** index번째 값. 줄이 짧아 값이 없으면 빈 문자열을 반환한다. */
    public String field(int index) {
        return index < fields.size() ? fields.get(index) : "";
    }

    private static List<String> split(String line) {
        char delimiter = line.indexOf('\t') >= 0 ? '\t' : ',';
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == QUOTE && quoted && i + 1 < line.length() && line.charAt(i + 1) == QUOTE) {
                current.append(QUOTE);
                i++;
            } else if (c == QUOTE && (quoted || current.toString().isBlank())) {
                quoted = !quoted;
            } else if (c == delimiter && !quoted) {
                fields.add(current.toString().strip());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString().strip());
        return fields;
    }
}
