package com.feple.feple_backend.admin.scraper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** 외부 서버 응답을 상한까지만 읽는다 — Content-Length를 믿지 않고 실제 읽은 양으로 끊는다. */
final class BoundedBody {

    private static final int BUFFER_BYTES = 8192;

    private BoundedBody() {}

    static byte[] read(InputStream in, long maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[BUFFER_BYTES];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("응답 크기가 허용 범위를 초과했습니다.");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
