package com.feple.feple_backend.admin.scraper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import org.springframework.web.multipart.MultipartFile;

/** 내려받은 이미지를 관리자가 직접 올린 파일과 같은 업로드 경로로 넘기기 위한 어댑터 */
final class DownloadedImage implements MultipartFile {

    // 저장할 때 항상 JPEG로 변환되고 형식은 내용으로 판별되므로 이름은 확장자 검증만 통과하면 된다
    private static final String FILE_NAME = "download.jpg";

    private final byte[] content;

    DownloadedImage(byte[] content) {
        this.content = content.clone();
    }

    @Override public String getName() { return FILE_NAME; }
    @Override public String getOriginalFilename() { return FILE_NAME; }
    @Override public String getContentType() { return null; }
    @Override public boolean isEmpty() { return content.length == 0; }
    @Override public long getSize() { return content.length; }
    @Override public byte[] getBytes() { return content.clone(); }
    @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }

    @Override
    public void transferTo(File dest) throws IOException {
        Files.write(dest.toPath(), content);
    }
}
