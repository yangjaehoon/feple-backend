package com.feple.feple_backend.admin.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;

class AdminPagesTest {

    @Test
    void 요청한_페이지를_자르고_범위를_넘으면_마지막_페이지를_준다() {
        List<Integer> items = List.of(1, 2, 3, 4, 5);

        Page<Integer> second = AdminPages.slice(items, 1, 2);
        Page<Integer> beyond = AdminPages.slice(items, 9, 2);

        assertThat(second.getContent()).containsExactly(3, 4);
        assertThat(beyond.getNumber()).isEqualTo(2);
        assertThat(beyond.getContent()).containsExactly(5);
        assertThat(AdminPages.slice(List.of(), 3, 2).getContent()).isEmpty();
        assertThat(AdminPages.slice(items, -1, 2).getNumber()).isZero();
    }
}
