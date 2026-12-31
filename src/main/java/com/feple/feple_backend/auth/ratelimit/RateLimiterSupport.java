package com.feple.feple_backend.auth.ratelimit;

import com.feple.feple_backend.global.exception.TooManyRequestsException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;

import java.time.Duration;

/**
 * 키(IP/사용자ID 등)별로 Caffeine 캐시에 Bucket4j 버킷을 두고 토큰을 소비하는 공통 구현.
 * 각 RateLimiter는 이 클래스에 위임하고, 자신만의 한도/캐시 파라미터만 지정한다.
 */
public final class RateLimiterSupport {

    static final String TOO_MANY_REQUESTS_MESSAGE = "요청이 너무 많습니다. 잠시 후 다시 시도해주세요.";

    private static final Duration CLIENT_IP_CACHE_EXPIRE_AFTER_ACCESS = Duration.ofMinutes(15);
    private static final long CLIENT_IP_CACHE_MAX_SIZE = 10_000;

    private final Cache<String, Bucket> cache;
    private final int capacity;
    private final Duration refillPeriod;

    public RateLimiterSupport(Duration cacheExpireAfterAccess, long cacheMaximumSize,
                        int capacity, Duration refillPeriod) {
        this.cache = Caffeine.newBuilder()
                .expireAfterAccess(cacheExpireAfterAccess)
                .maximumSize(cacheMaximumSize)
                .build();
        this.capacity = capacity;
        this.refillPeriod = refillPeriod;
    }

    /** 클라이언트 IP별 제한(로그인·토큰 갱신) — 15분 미접근 시 만료, 최대 10,000개 IP 저장. */
    static RateLimiterSupport perClientIp(int capacity, Duration refillPeriod) {
        return new RateLimiterSupport(CLIENT_IP_CACHE_EXPIRE_AFTER_ACCESS, CLIENT_IP_CACHE_MAX_SIZE,
                capacity, refillPeriod);
    }

    public boolean tryConsume(String key) {
        return resolveBucket(key).tryConsume(1);
    }

    /**
     * 토큰을 쓰지 않고 이 키가 한도를 다 썼는지만 본다. 한 번도 소비한 적 없는 키는 버킷을 만들지 않는다
     * — 시도 전에 잠금 여부만 확인하는 경로(관리자 로그인)가 키마다 캐시를 채우지 않게 하기 위함.
     */
    public boolean isExhausted(String key) {
        Bucket bucket = cache.getIfPresent(key);
        return bucket != null && bucket.getAvailableTokens() <= 0;
    }

    void checkOrThrow(String key) {
        if (!tryConsume(key)) {
            throw new TooManyRequestsException(TOO_MANY_REQUESTS_MESSAGE);
        }
    }

    private Bucket resolveBucket(String key) {
        return cache.get(key, k -> Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillGreedy(capacity, refillPeriod)
                        .build())
                .build());
    }
}
