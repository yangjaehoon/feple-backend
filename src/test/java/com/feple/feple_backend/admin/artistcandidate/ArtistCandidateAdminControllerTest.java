package com.feple.feple_backend.admin.artistcandidate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feple.feple_backend.admin.log.AdminAction;
import com.feple.feple_backend.admin.log.AdminLogService;
import com.feple.feple_backend.artist.service.ArtistAdminService;
import com.feple.feple_backend.artistcandidate.dto.CandidateListQuery;
import com.feple.feple_backend.artistcandidate.entity.CandidateNames;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateRegistrationService;
import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class ArtistCandidateAdminControllerTest {

    @Mock ArtistCandidateService artistCandidateService;
    @Mock ArtistCandidateRegistrationService artistCandidateRegistrationService;
    @Mock ArtistAdminService artistAdminService;
    @Mock AdminLogService adminLogService;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ArtistCandidateAdminController controller = new ArtistCandidateAdminController(
                artistCandidateService, artistCandidateRegistrationService, artistAdminService, adminLogService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void 목록_keyword_파라미터가_앞뒤_공백을_지운_검색어로_전달된다() throws Exception {
        given(artistCandidateService.search(any())).willReturn(List.of());

        mockMvc.perform(get("/admin/artist-candidates").param("keyword", "  실리카겔 ")).andExpect(status().isOk());

        ArgumentCaptor<CandidateListQuery> captor = ArgumentCaptor.forClass(CandidateListQuery.class);
        then(artistCandidateService).should().search(captor.capture());
        assertThat(captor.getValue().keyword()).isEqualTo("실리카겔");
    }

    @Test
    void 후보를_직접_추가하면_새_후보_상세로_이동한다() throws Exception {
        given(artistCandidateService.create(new CandidateNames("새밴드", "New Band", ""))).willReturn(12L);

        mockMvc.perform(post("/admin/artist-candidates")
                        .param("name", "새밴드").param("nameEn", "New Band").param("aliases", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/artist-candidates/12"))
                .andExpect(flash().attributeExists("successMessage"));
        then(adminLogService).should().log(AdminAction.ARTIST_CANDIDATE_CREATE, "ARTIST_CANDIDATE", 12L, "새밴드");
    }

    @Test
    void 후보_추가가_거부되면_이유를_보여주고_목록으로_돌아간다() throws Exception {
        given(artistCandidateService.create(any()))
                .willThrow(new InvalidRequestException("같은 이름의 후보가 이미 있습니다. 목록에서 찾아 이름을 고쳐주세요: 새밴드"));

        mockMvc.perform(post("/admin/artist-candidates").param("name", "새밴드"))
                .andExpect(redirectedUrl("/admin/artist-candidates"))
                .andExpect(flash().attribute("errorMessage",
                        "같은 이름의 후보가 이미 있습니다. 목록에서 찾아 이름을 고쳐주세요: 새밴드"));
        then(adminLogService).should(never()).log(any(), any(), anyLong(), any());
    }

    @Test
    void 일괄_삭제_뒤_보던_조건_그대로_목록으로_돌아간다() throws Exception {
        given(artistCandidateService.deleteAll(List.of(3L, 4L))).willReturn(2);

        mockMvc.perform(post("/admin/artist-candidates/bulk")
                        .param("ids", "3", "4").param("action", "DELETE")
                        .param("status", "ALL").param("ready", "true").param("keyword", "밴드"))
                .andExpect(redirectedUrl("/admin/artist-candidates?status=ALL&ready=true&keyword=%EB%B0%B4%EB%93%9C"))
                .andExpect(flash().attribute("successMessage", "선택한 2명 중 2명을 삭제했습니다."));
        then(adminLogService).should().log(eq(AdminAction.ARTIST_CANDIDATE_BULK_DELETE), eq("ARTIST_CANDIDATE"),
                isNull(), any());
    }

    @Test
    void 일괄_제외는_건너뛴_후보가_있으면_바뀐_수만_알려준다() throws Exception {
        given(artistCandidateService.ignoreAll(List.of(3L, 4L, 5L))).willReturn(1);

        mockMvc.perform(post("/admin/artist-candidates/bulk")
                        .param("ids", "3", "4", "5").param("action", "IGNORE"))
                .andExpect(redirectedUrl("/admin/artist-candidates"))
                .andExpect(flash().attribute("successMessage",
                        "선택한 3명 중 1명을 후보에서 제외했습니다(등록 완료·이미 제외된 후보는 건너뜀)."));
    }

    @Test
    void 일괄_작업을_고르지_않으면_안내한다() throws Exception {
        mockMvc.perform(post("/admin/artist-candidates/bulk").param("ids", "3"))
                .andExpect(redirectedUrl("/admin/artist-candidates"))
                .andExpect(flash().attribute("errorMessage", "적용할 작업을 골라주세요."));
        then(artistCandidateService).should(never()).deleteAll(any());
        then(artistCandidateService).should(never()).ignoreAll(any());
    }
}
