package com.feple.feple_backend.post.service;

import com.feple.feple_backend.auth.jwt.JwtProperties;
import com.feple.feple_backend.file.S3PathConstants;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.file.service.S3ObjectVerificationService;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.post.repository.PostImageRepository;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 게시글 사진의 S3 키를 발급하고, 글 작성·수정 때 제출된 키가 본인이 올린 것인지 확인한다.
 *
 * <p>사진 주소는 비로그인 사용자에게도 공개되므로 키에 회원 번호를 넣으면 익명 글의 작성자가 드러난다.
 * 회원별로 고정된 값(해시한 폴더 등)도 같은 사람의 익명 글과 실명 글을 이어 주므로 쓰지 않는다.
 * 대신 업로드마다 새 UUID를 만들고 "회원 번호 + UUID"의 서명을 붙여, 서버만 소유자를 확인할 수 있게 한다.
 */
@Service
@RequiredArgsConstructor
public class PostImageKeyService {

    private static final String MAC_ALGORITHM = "HmacSHA256";
    // JWT와 같은 비밀값을 쓰므로 서명 대상이 겹치지 않도록 용도를 앞에 붙인다.
    private static final String MAC_PURPOSE = "post-image";
    private static final int SIGNATURE_BYTES = 16;
    private static final Pattern ISSUED_KEY = Pattern.compile(
            Pattern.quote(S3PathConstants.POST_IMAGES + "/")
                    + "(?<id>[0-9a-f-]{36})-(?<signature>[0-9a-f]{" + SIGNATURE_BYTES * 2 + "})\\.[a-z]+");

    private final JwtProperties jwtProperties;
    private final FileStorageService fileStorageService;
    private final S3ObjectVerificationService s3ObjectVerificationService;
    private final PostImageRepository postImageRepository;

    public String issueKey(Long userId, String extension) {
        String id = UUID.randomUUID().toString();
        return S3PathConstants.POST_IMAGES + "/" + id + "-" + sign(userId, id) + "." + extension;
    }

    /** 새 글에 첨부할 사진을 검증하고 저장할 키 목록으로 바꾼다. */
    List<String> resolveForCreate(List<String> submitted, Long userId) {
        return resolve(submitted, userId, Set.of());
    }

    /**
     * 수정할 글에 첨부할 사진을 검증하고 저장할 키 목록으로 바꾼다. 이미 그 글에 달린 사진은
     * 서명이 없는 예전 키이거나 비밀값이 바뀐 뒤여도 그대로 유지할 수 있다.
     */
    List<String> resolveForUpdate(List<String> submitted, Long userId, Long postId) {
        if (submitted == null || submitted.isEmpty()) return List.of();
        return resolve(submitted, userId, Set.copyOf(postImageRepository.findImageKeysByPostIds(List.of(postId))));
    }

    private List<String> resolve(List<String> submitted, Long userId, Set<String> attachedKeys) {
        if (submitted == null) return List.of();
        return submitted.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> resolveKey(value, userId, attachedKeys))
                .toList();
    }

    // 앱은 응답의 imageUrls(전체 URL)를 수정 요청에 그대로 돌려보내므로 URL도 키로 되돌려 받는다.
    private String resolveKey(String submitted, Long userId, Set<String> attachedKeys) {
        String key = fileStorageService.toObjectKey(submitted);
        if (key == null || !(attachedKeys.contains(key) || isIssuedTo(key, userId))) {
            throw new InvalidRequestException("잘못된 오브젝트 키입니다.");
        }
        s3ObjectVerificationService.verifyImageObject(key);
        return key;
    }

    private boolean isIssuedTo(String key, Long userId) {
        Matcher matcher = ISSUED_KEY.matcher(key);
        return matcher.matches() && MessageDigest.isEqual(
                sign(userId, matcher.group("id")).getBytes(StandardCharsets.US_ASCII),
                matcher.group("signature").getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(Long userId, String id) {
        try {
            Mac mac = Mac.getInstance(MAC_ALGORITHM);
            mac.init(new SecretKeySpec(jwtProperties.secret().getBytes(StandardCharsets.UTF_8), MAC_ALGORITHM));
            byte[] digest = mac.doFinal((MAC_PURPOSE + ":" + userId + ":" + id).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, SIGNATURE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("게시글 사진 키 서명에 실패했습니다.", e);
        }
    }
}
