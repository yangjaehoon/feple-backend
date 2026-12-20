package com.feple.feple_backend.admin.scraper;

import com.feple.feple_backend.file.ImageUploadPolicy;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 관리자가 적은 이미지 주소의 파일을 서버가 대신 내려받는다. 결과는 직접 올린 파일과 똑같이
 * FileStorageService의 검증·리사이즈를 거친다. 내부망 접근은 SSRF 방어 클라이언트가 막는다.
 */
@Slf4j
@Component
public class RemoteImageFetcher {

    private static final String USER_AGENT = "Mozilla/5.0 (compatible; FepleAdmin/1.0)";

    private final CloseableHttpClient httpClient;

    public RemoteImageFetcher(CloseableHttpClient safeScraperHttpClient) {
        this.httpClient = safeScraperHttpClient;
    }

    public MultipartFile fetch(String url) {
        String trimmed = url.strip();
        SsrfUrlValidator.validate(trimmed);
        // 한글 경로를 그대로 넘기면 HttpClient가 '?'로 바꿔 보내므로 퍼센트 인코딩한다
        HttpGet request = new HttpGet(URI.create(trimmed).toASCIIString());
        request.setHeader("User-Agent", USER_AGENT);
        request.setHeader("Accept", "image/*");
        try {
            return new DownloadedImage(httpClient.execute(request, RemoteImageFetcher::readImage));
        } catch (IOException e) {
            log.warn("이미지 내려받기 실패 url={}", trimmed, e);
            throw new InvalidRequestException("이미지를 내려받지 못했습니다. 주소를 확인하거나 파일로 올려주세요.");
        }
    }

    private static byte[] readImage(ClassicHttpResponse response) throws IOException {
        int status = response.getCode();
        HttpEntity entity = response.getEntity();
        if (status < 200 || status >= 300 || entity == null) {
            throw new IOException("이미지 요청 실패: HTTP " + status);
        }
        String contentType = entity.getContentType();
        // 이미지가 실린 웹페이지 주소를 넣는 실수를 구분해 알려준다. 실제 이미지인지는 리사이즈할 때 확인된다.
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("text/")) {
            throw new InvalidRequestException("이미지 파일의 주소가 아닙니다. 이미지를 우클릭해 복사한 이미지 주소를 넣어주세요.");
        }
        return BoundedBody.read(entity.getContent(), ImageUploadPolicy.MAX_IMAGE_UPLOAD_BYTES);
    }
}
