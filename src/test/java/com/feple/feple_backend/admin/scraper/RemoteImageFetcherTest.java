package com.feple.feple_backend.admin.scraper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.feple.feple_backend.file.ImageUploadPolicy;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.multipart.MultipartFile;

class RemoteImageFetcherTest {

    private static final String URL = "http://8.8.8.8/photo";

    private static RemoteImageFetcher fetcherReturning(int status, byte[] body, ContentType type) throws Exception {
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);
        ClassicHttpResponse response = mock(ClassicHttpResponse.class);
        given(response.getCode()).willReturn(status);
        given(response.getEntity()).willReturn(new ByteArrayEntity(body, type));
        doAnswer(invocation -> {
            HttpClientResponseHandler<?> handler = invocation.getArgument(1);
            return handler.handleResponse(response);
        }).when(httpClient).execute(any(ClassicHttpRequest.class), any(HttpClientResponseHandler.class));
        return new RemoteImageFetcher(httpClient);
    }

    @Test
    void 내려받은_이미지를_업로드_파일로_돌려준다() throws Exception {
        MultipartFile image = fetcherReturning(200, new byte[]{1, 2, 3}, ContentType.IMAGE_PNG).fetch(" " + URL + " ");

        assertThat(image.getBytes()).containsExactly(1, 2, 3);
        assertThat(image.getSize()).isEqualTo(3);
        assertThat(image.getOriginalFilename()).endsWith(".jpg");
    }

    @Test
    void 웹페이지_주소면_이미지_주소가_아니라고_알린다() throws Exception {
        RemoteImageFetcher fetcher = fetcherReturning(200, new byte[]{1}, ContentType.TEXT_HTML);

        assertThatThrownBy(() -> fetcher.fetch(URL))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("이미지 파일의 주소가 아닙니다");
    }

    @Test
    void 응답_오류나_너무_큰_파일은_내려받지_않는다() throws Exception {
        RemoteImageFetcher notFound = fetcherReturning(404, new byte[]{1}, ContentType.IMAGE_PNG);
        RemoteImageFetcher tooLarge = fetcherReturning(200,
                new byte[(int) ImageUploadPolicy.MAX_IMAGE_UPLOAD_BYTES + 1], ContentType.IMAGE_PNG);

        assertThatThrownBy(() -> notFound.fetch(URL))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("내려받지 못했습니다");
        assertThatThrownBy(() -> tooLarge.fetch(URL))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("내려받지 못했습니다");
    }

    @Test
    void 내부망_주소는_요청하지_않고_거부한다() {
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);

        assertThatThrownBy(() -> new RemoteImageFetcher(httpClient).fetch("http://169.254.169.254/latest"))
                .isInstanceOf(InvalidRequestException.class);
        verifyNoInteractions(httpClient);
    }

    @Test
    void 한글_경로는_퍼센트_인코딩해_요청한다() throws Exception {
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);
        ArgumentCaptor<ClassicHttpRequest> request = ArgumentCaptor.forClass(ClassicHttpRequest.class);
        given(httpClient.execute(request.capture(), any(HttpClientResponseHandler.class))).willReturn(new byte[]{1});

        new RemoteImageFetcher(httpClient).fetch("http://8.8.8.8/가.jpg");

        assertThat(request.getValue().getPath()).isEqualTo("/%EA%B0%80.jpg");
    }
}
