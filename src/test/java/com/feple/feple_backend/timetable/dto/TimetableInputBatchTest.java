package com.feple.feple_backend.timetable.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class TimetableInputBatchTest {

    @Test
    void 폼_값으로_내보낸_입력_시각을_그대로_다시_읽는다() {
        TimetableInputBatch batch = new TimetableInputBatch(LocalDateTime.of(2026, 12, 22, 15, 44, 0, 120_000), 12);

        assertThat(TimetableInputBatch.parseValue(batch.value())).isEqualTo(batch.inputAt());
        assertThat(batch.label()).isEqualTo("12월 22일 15:44:00 입력 · 공연 12개");
    }

    @Test
    void 비었거나_읽을_수_없는_값은_안내_메시지로_거부한다() {
        assertThatThrownBy(() -> TimetableInputBatch.parseValue(" ")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> TimetableInputBatch.parseValue("어제")).isInstanceOf(InvalidRequestException.class);
    }
}
