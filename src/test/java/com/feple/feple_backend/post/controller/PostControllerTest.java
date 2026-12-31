package com.feple.feple_backend.post.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feple.feple_backend.file.dto.S3PresignedUrlResult;
import com.feple.feple_backend.file.service.S3PresignService;
import com.feple.feple_backend.global.exception.GlobalExceptionHandler;
import com.feple.feple_backend.post.dto.CursorPage;
import com.feple.feple_backend.post.dto.PostResponseDto;
import com.feple.feple_backend.post.service.PostImageKeyService;
import com.feple.feple_backend.post.service.PostLikeService;
import com.feple.feple_backend.post.service.PostScrapService;
import com.feple.feple_backend.post.service.PostSearchService;
import com.feple.feple_backend.post.service.PostService;
import com.feple.feple_backend.support.AuthTestHelper;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class PostControllerTest {

    @Mock PostService postService;
    @Mock PostSearchService postSearchService;
    @Mock PostLikeService postLikeService;
    @Mock PostScrapService postScrapService;
    @Mock PostImageKeyService postImageKeyService;
    @Mock S3PresignService s3PresignService;

    @InjectMocks PostController controller;

    MockMvc mockMvc;

    // AuthTestHelper.userAuth()가 SecurityContextHolder에 직접 세팅하므로
    // 다른 테스트(클래스)가 남긴 인증 정보가 섞이지 않도록 시작 전에도 정리한다.
    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // 이 클래스가 다음 테스트(클래스)로 인증 정보를 남기지 않도록 정리한다.
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 게시글_단건_조회() throws Exception {
        PostResponseDto dto = mock(PostResponseDto.class);
        given(postService.getPost(eq(1L), isNull())).willReturn(dto);

        mockMvc.perform(get("/posts/1"))
                .andExpect(status().isOk());
    }

    @Test
    void 인기_게시글_조회() throws Exception {
        given(postService.getPopularPosts(isNull())).willReturn(List.of());

        mockMvc.perform(get("/posts/popular"))
                .andExpect(status().isOk());
    }

    @Test
    void 자유_게시글_목록_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByBoardTypeLatest(any(), any())).willReturn(page);

        mockMvc.perform(get("/posts/free"))
                .andExpect(status().isOk());
    }

    @Test
    void 게시글_작성_성공() throws Exception {
        given(postService.createPost(any(), eq(1L), any())).willReturn(42L);

        mockMvc.perform(post("/posts/free")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"테스트 제목\",\"content\":\"테스트 내용\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void 게시글_좋아요_토글() throws Exception {
        given(postLikeService.toggleLike(1L, 1L)).willReturn(true);

        mockMvc.perform(post("/posts/1/like")
                        .with(AuthTestHelper.userAuth(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void 게시글_삭제_성공() throws Exception {
        mockMvc.perform(delete("/posts/1")
                        .with(AuthTestHelper.userAuth(1L)))
                .andExpect(status().isNoContent());
    }

    @Test
    void 게시글_검색_성공() throws Exception {
        given(postSearchService.searchPosts("테스트", null, null)).willReturn(List.of());

        mockMvc.perform(get("/posts/search")
                        .param("keyword", "테스트"))
                .andExpect(status().isOk());
    }

    @Test
    void 이미지_업로드_URL_허용된_타입_성공() throws Exception {
        S3PresignedUrlResult result = new S3PresignedUrlResult("https://s3.example.com/upload", "posts/image.jpg");
        given(postImageKeyService.issueKey(1L, "jpg")).willReturn("posts/image.jpg");
        given(s3PresignService.presignPut("posts/image.jpg", "image/jpeg")).willReturn(result);

        mockMvc.perform(post("/posts/image-upload-url")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/jpeg\",\"extension\":\"jpg\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void 이미지_업로드_URL_확장자_타입_불일치면_400() throws Exception {
        mockMvc.perform(post("/posts/image-upload-url")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/gif\",\"extension\":\"jpg\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 좋아요_여부_조회() throws Exception {
        given(postLikeService.isLikedByUser(1L, 1L)).willReturn(true);

        mockMvc.perform(get("/posts/1/liked")
                        .with(AuthTestHelper.userAuth(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void 자유_게시글_인기순_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByBoardTypePopular(any(), any())).willReturn(page);

        mockMvc.perform(get("/posts/free").param("sort", "popular"))
                .andExpect(status().isOk());
    }

    @Test
    void 동행_게시글_작성_성공() throws Exception {
        given(postService.createPost(any(), eq(1L), any())).willReturn(42L);

        mockMvc.perform(post("/posts/mate")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void 동행_게시글_목록_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByBoardTypeLatest(any(), any())).willReturn(page);

        mockMvc.perform(get("/posts/mate"))
                .andExpect(status().isOk());
    }

    @Test
    void 게시글_수정_성공() throws Exception {
        mockMvc.perform(put("/posts/1")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"수정 제목\",\"content\":\"수정 내용\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void 스크랩_여부_조회() throws Exception {
        given(postScrapService.isScrapedByUser(1L, 1L)).willReturn(true);

        mockMvc.perform(get("/posts/1/scraped")
                        .with(AuthTestHelper.userAuth(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void 스크랩_토글() throws Exception {
        given(postScrapService.toggleScrap(1L, 1L)).willReturn(true);

        mockMvc.perform(post("/posts/1/scrap")
                        .with(AuthTestHelper.userAuth(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void 내_스크랩_목록_조회() throws Exception {
        given(postScrapService.getMyScraps(1L)).willReturn(List.of());

        mockMvc.perform(get("/posts/scrapped")
                        .with(AuthTestHelper.userAuth(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void 아티스트_게시글_목록_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByArtistIdPaged(eq(1L), any())).willReturn(page);

        mockMvc.perform(get("/posts/artist/1"))
                .andExpect(status().isOk());
    }

    @Test
    void 아티스트_게시글_작성() throws Exception {
        given(postService.createArtistPost(eq(1L), any(), eq(1L))).willReturn(42L);

        mockMvc.perform(post("/posts/artist/1")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void 페스티벌_게시글_목록_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByFestivalIdPaged(eq(1L), any())).willReturn(page);

        mockMvc.perform(get("/posts/festival/1"))
                .andExpect(status().isOk());
    }

    @Test
    void 페스티벌_게시글_작성() throws Exception {
        given(postService.createFestivalPost(eq(1L), any(), eq(1L))).willReturn(42L);

        mockMvc.perform(post("/posts/festival/1")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void 페스티벌_인기_게시글_조회() throws Exception {
        given(postService.getPopularFestivalPosts(eq(1L), any())).willReturn(List.of());

        mockMvc.perform(get("/posts/festival/1/popular"))
                .andExpect(status().isOk());
    }

    @Test
    void 페스티벌_동행_게시글_목록_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByFestivalIdAndBoardTypePaged(eq(1L), any(), any())).willReturn(page);

        mockMvc.perform(get("/posts/festival/1/companion"))
                .andExpect(status().isOk());
    }

    @Test
    void 페스티벌_동행_게시글_작성() throws Exception {
        given(postService.createFestivalTypedPost(eq(1L), any(), eq(1L), any())).willReturn(42L);

        mockMvc.perform(post("/posts/festival/1/companion")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void 페스티벌_티켓_게시글_목록_조회() throws Exception {
        CursorPage<PostResponseDto> page = new CursorPage<>(List.of(), null, false);
        given(postService.getPostsByFestivalIdAndBoardTypePaged(eq(1L), any(), any())).willReturn(page);

        mockMvc.perform(get("/posts/festival/1/ticket"))
                .andExpect(status().isOk());
    }

    @Test
    void 페스티벌_티켓_게시글_작성() throws Exception {
        given(postService.createFestivalTypedPost(eq(1L), any(), eq(1L), any())).willReturn(42L);

        mockMvc.perform(post("/posts/festival/1/ticket")
                        .with(AuthTestHelper.userAuth(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void 조회수_증가() throws Exception {
        mockMvc.perform(post("/posts/1/view"))
                .andExpect(status().isNoContent());
    }
}
