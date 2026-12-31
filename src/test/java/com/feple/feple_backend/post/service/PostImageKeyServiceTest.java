package com.feple.feple_backend.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.feple.feple_backend.auth.jwt.JwtProperties;
import com.feple.feple_backend.file.CdnProperties;
import com.feple.feple_backend.file.S3Properties;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.file.service.ImageResizeService;
import com.feple.feple_backend.file.service.S3ObjectVerificationService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.post.repository.PostImageRepository;
import io.awspring.cloud.s3.S3Template;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class PostImageKeyServiceTest {

    private static final Long USER_ID = 987654L;
    private static final Long POST_ID = 10L;

    private final S3ObjectVerificationService verification = mock(S3ObjectVerificationService.class);
    private final PostImageRepository postImageRepository = mock(PostImageRepository.class);
    private final FileStorageService fileStorageService = new FileStorageService(mock(S3Template.class),
            mock(ImageResizeService.class), new S3Properties("bucket", 10L, 168L), new CdnProperties(""));
    private final PostImageKeyService service = serviceWithSecret("secret-a");

    private PostImageKeyService serviceWithSecret(String secret) {
        return new PostImageKeyService(new JwtProperties(secret, 1L, 1L), fileStorageService, verification, postImageRepository);
    }

    private void assertRejected(String submitted, Long userId) {
        List<String> images = List.of(submitted);
        assertThatThrownBy(() -> service.resolveForCreate(images, userId)).isInstanceOf(InvalidRequestException.class);
        verify(verification, never()).verifyImageObject(any());
    }

    @Test
    void 발급된_키에는_회원번호가_없고_같은_회원의_키끼리도_공통점이_없다() {
        String first = service.issueKey(USER_ID, "jpg");
        String second = service.issueKey(USER_ID, "jpg");

        assertThat(first).matches("posts/[0-9a-f-]{36}-[0-9a-f]{32}\\.jpg").doesNotContain("/" + USER_ID + "/");
        assertThat(first.substring(first.lastIndexOf('-'))).isNotEqualTo(second.substring(second.lastIndexOf('-')));
    }

    @Test
    void 본인에게_발급된_키는_S3_확인_후_허용한다() {
        String key = service.issueKey(USER_ID, "jpg");

        assertThat(service.resolveForCreate(List.of(key), USER_ID)).containsExactly(key);
        verify(verification).verifyImageObject(key);
    }

    @Test
    void 남에게_발급된_키는_거부한다() {
        assertRejected(service.issueKey(2L, "jpg"), USER_ID);
    }

    @Test
    void 서명이_없는_예전_형식의_키는_새_글에_쓸_수_없다() {
        assertRejected("posts/" + USER_ID + "/photo.jpg", USER_ID);
    }

    @Test
    void 외부_주소는_거부한다() {
        assertRejected("https://evil.example.com/" + service.issueKey(USER_ID, "jpg"), USER_ID);
    }

    @Test
    void 비어있는_값은_건너뛰고_null은_빈_목록이_된다() {
        assertThat(service.resolveForCreate(Arrays.asList(null, " "), USER_ID)).isEmpty();
        assertThat(service.resolveForCreate(null, USER_ID)).isEmpty();
        assertThat(service.resolveForUpdate(null, USER_ID, POST_ID)).isEmpty();
    }

    @Test
    void 수정할_때_이미_달린_사진은_전체_주소로_보내도_키로_유지된다() {
        String legacyKey = "posts/" + USER_ID + "/photo.jpg";
        String rotatedKey = serviceWithSecret("secret-b").issueKey(USER_ID, "png");
        String newKey = service.issueKey(USER_ID, "jpg");
        given(postImageRepository.findImageKeysByPostIds(List.of(POST_ID))).willReturn(List.of(legacyKey, rotatedKey));

        List<String> submitted = List.of(fileStorageService.buildUrl(legacyKey), fileStorageService.buildUrl(rotatedKey), newKey);

        assertThat(service.resolveForUpdate(submitted, USER_ID, POST_ID)).containsExactly(legacyKey, rotatedKey, newKey);
    }

    @Test
    void 수정할_때도_그_글에_없는_남의_사진은_거부한다() {
        given(postImageRepository.findImageKeysByPostIds(List.of(POST_ID))).willReturn(List.of("posts/mine.jpg"));
        List<String> submitted = List.of(service.issueKey(2L, "jpg"));

        assertThatThrownBy(() -> service.resolveForUpdate(submitted, USER_ID, POST_ID))
                .isInstanceOf(InvalidRequestException.class);
    }
}
