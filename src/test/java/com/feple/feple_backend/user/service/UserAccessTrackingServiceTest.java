package com.feple.feple_backend.user.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;

@ExtendWith(MockitoExtension.class)
class UserAccessTrackingServiceTest {

    @Mock
    UserAccessLogWriter userAccessLogWriter;

    @InjectMocks
    UserAccessTrackingService userAccessTrackingService;

    @Test
    void 같은_날_두번째_요청은_다시_기록하지_않는다() {
        userAccessTrackingService.recordAccess(1L);
        userAccessTrackingService.recordAccess(1L);

        verify(userAccessLogWriter, times(1)).persist(eq(1L), any());
    }

    // 풀 포화로 거부된 기록은 "오늘 기록함" 표시를 남기지 않아야 다음 요청에서 다시 시도된다
    @Test
    void 기록이_거부되면_다음_요청에서_다시_시도한다() {
        willThrow(new TaskRejectedException("포화"))
                .willDoNothing()
                .given(userAccessLogWriter).persist(eq(1L), any());

        userAccessTrackingService.recordAccess(1L);
        userAccessTrackingService.recordAccess(1L);
        userAccessTrackingService.recordAccess(1L);

        verify(userAccessLogWriter, times(2)).persist(eq(1L), any());
    }
}
