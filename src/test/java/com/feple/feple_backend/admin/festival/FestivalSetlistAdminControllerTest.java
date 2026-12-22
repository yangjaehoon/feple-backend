package com.feple.feple_backend.admin.festival;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.admin.support.BulkInputRunner;
import com.feple.feple_backend.artist.song.service.SetlistBulkService;
import com.feple.feple_backend.global.bulk.BulkResult;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class FestivalSetlistAdminControllerTest {

    @Mock SetlistBulkService setlistBulkService;
    @Mock AdminLogService adminLogService;

    @Spy BulkInputRunner bulkInputRunner = new BulkInputRunner(TransactionOperations.withoutTransaction());
    @InjectMocks FestivalSetlistAdminController controller;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void 셋리스트_일괄_입력_결과를_전달하고_로그를_남긴다() throws Exception {
        BulkResult result = new BulkResult(List.of(BulkResult.Row.skipped("아이유 - 좋은 날", "이미 있음")));
        given(setlistBulkService.addSongs(7L, "아이유, 좋은 날", "https://src.example")).willReturn(result);

        mockMvc.perform(post("/admin/festivals/7/setlist/bulk").param("setlistText", "아이유, 좋은 날")
                        .param("sourceUrl", "https://src.example"))
                .andExpect(redirectedUrl("/admin/festivals/7#setlist"))
                .andExpect(flash().attribute("bulkResult", result));

        verify(adminLogService).log(AdminAction.ARTIST_SETLIST_SAVE, "FESTIVAL", 7L,
                "일괄 입력 추가 0건, 건너뜀 1건, 실패 0건");
    }

    @Test
    void 예상치_못한_오류는_일반_메시지로_알린다() throws Exception {
        given(setlistBulkService.addSongs(any(), any(), any())).willThrow(new RuntimeException("내부 오류"));

        mockMvc.perform(post("/admin/festivals/7/setlist/bulk").param("setlistText", "x"))
                .andExpect(flash().attribute("errorMessage", "셋리스트 일괄 입력 중 오류가 발생했습니다."));
        verifyNoInteractions(adminLogService);
    }
}
