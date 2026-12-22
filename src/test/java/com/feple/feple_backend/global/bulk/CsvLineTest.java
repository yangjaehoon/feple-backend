package com.feple.feple_backend.global.bulk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvLineTest {

    private static List<String> fields(String line) {
        return CsvLine.parse(line, 10).get(0).fields();
    }

    @Test
    void 쉼표와_탭을_구분자로_받는다() {
        assertThat(fields("아이유, 좋은 날 ,밤편지")).containsExactly("아이유", "좋은 날", "밤편지");
        assertThat(fields("아이유\t좋은 날, 그리고")).containsExactly("아이유", "좋은 날, 그리고");
    }

    @Test
    void 큰따옴표로_감싼_쉼표는_값으로_본다() {
        assertThat(fields("가수, \"하나, 둘\", \"그는 \"\"왕\"\"\"")).containsExactly("가수", "하나, 둘", "그는 \"왕\"");
    }

    @Test
    void 빈_줄은_건너뛰고_없는_값은_빈_문자열이다() {
        List<CsvLine> lines = CsvLine.parse("a,b\n\n  \nc", 10);

        assertThat(lines).hasSize(2);
        assertThat(lines.get(1).field(5)).isEmpty();
        assertThat(fields("\t좋은 날")).containsExactly("", "좋은 날");
    }

    @Test
    void 내용이_없거나_너무_많으면_거부한다() {
        assertThatThrownBy(() -> CsvLine.parse(" \n ", 10)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> CsvLine.parse("a\nb\nc", 2))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("최대 2줄");
    }

    @Test
    void format은_parse가_같은_값으로_다시_읽도록_쓴다() {
        String line = CsvLine.format("아이유", "하나, 둘", "말\"따옴표\"");

        assertThat(CsvLine.parse(line, 1).get(0).fields()).containsExactly("아이유", "하나, 둘", "말\"따옴표\"");
    }
}
