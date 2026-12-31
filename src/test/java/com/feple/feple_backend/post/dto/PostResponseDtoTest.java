package com.feple.feple_backend.post.dto;

import static com.feple.feple_backend.support.TestEntityFactory.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.post.entity.BoardType;
import com.feple.feple_backend.post.entity.Post;
import com.feple.feple_backend.post.entity.PostImage;
import java.util.List;
import org.junit.jupiter.api.Test;

class PostResponseDtoTest {

    // 앱은 imageUrls를 그대로 이미지 주소로 쓴다 — 키만 내려주면 사진이 깨진다
    @Test
    void 이미지는_키가_아니라_전체_주소로_순서대로_내려준다() {
        FileStorageService fileStorageService = mock(FileStorageService.class);
        given(fileStorageService.buildUrl("posts/a.jpg")).willReturn("https://cdn.example.com/posts/a.jpg");
        given(fileStorageService.buildUrl("posts/b.jpg")).willReturn("https://cdn.example.com/posts/b.jpg");
        Post post = Post.builder().id(1L).title("제목").content("내용").user(user(1L)).boardType(BoardType.FREE)
                .images(List.of(new PostImage(null, "posts/a.jpg", 0), new PostImage(null, "posts/b.jpg", 1)))
                .build();

        PostResponseDto dto = PostResponseDto.from(post, false, fileStorageService);

        assertThat(dto.getImageUrls())
                .containsExactly("https://cdn.example.com/posts/a.jpg", "https://cdn.example.com/posts/b.jpg");
    }
}
