package com.feple.feple_backend.user.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AgePolicyTest {

    private final LocalDate today = LocalDate.of(2026, 9, 2);

    @Test
    void 만_14세_생일_당일이면_충족() {
        assertThat(AgePolicy.meetsMinimumAge(LocalDate.of(2012, 9, 2), today)).isTrue();
    }

    @Test
    void 만_14세_생일_하루_전이면_미충족() {
        assertThat(AgePolicy.meetsMinimumAge(LocalDate.of(2012, 9, 3), today)).isFalse();
    }

    @Test
    void 만_13세면_미충족() {
        assertThat(AgePolicy.meetsMinimumAge(LocalDate.of(2013, 1, 1), today)).isFalse();
    }

    @Test
    void 다시_가입할_날짜는_만_14세가_되는_달의_다음_달_1일() {
        assertThat(AgePolicy.rejoinAllowedFrom(LocalDate.of(2015, 3, 17))).isEqualTo(LocalDate.of(2029, 4, 1));
    }

    @Test
    void 만_14세가_되는_날이_1일이면_그날부터_다시_가입() {
        assertThat(AgePolicy.rejoinAllowedFrom(LocalDate.of(2015, 3, 1))).isEqualTo(LocalDate.of(2029, 3, 1));
    }

    @Test
    void 연말_생일이면_다음_해_1월_1일() {
        assertThat(AgePolicy.rejoinAllowedFrom(LocalDate.of(2015, 12, 20))).isEqualTo(LocalDate.of(2030, 1, 1));
    }

    @Test
    void 생년월일_null이면_미충족() {
        assertThat(AgePolicy.meetsMinimumAge(null, today)).isFalse();
    }
}
