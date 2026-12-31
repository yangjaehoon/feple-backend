package com.feple.feple_backend.user.entity;

import java.time.LocalDate;
import java.time.Period;

/**
 * 커뮤니티 서비스 이용 최소 연령 규칙. Apple App Store 심사 가이드라인 5.1.1(아동 개인정보)
 * 대응 — 만 {@value #MINIMUM_AGE}세 미만은 계정 생성이 차단되고 수집된 개인정보가 파기된다.
 * (한국 개인정보보호법상 만 14세 미만 법정대리인 동의 요건과도 일치)
 */
public final class AgePolicy {

    /** 이용 가능 최소 만 나이. */
    public static final int MINIMUM_AGE = 14;

    /** 최소 연령 미달로 이용이 차단될 때 사용자에게 보여주는 안내 문구. */
    public static final String UNDER_MINIMUM_AGE_MESSAGE =
            "만 " + MINIMUM_AGE + "세 미만은 커뮤니티 서비스를 이용할 수 없습니다.";

    private AgePolicy() {}

    public static int ageOn(LocalDate birthDate, LocalDate today) {
        return Period.between(birthDate, today).getYears();
    }

    /**
     * 최소 연령 미달로 막힌 계정이 다시 가입할 수 있는 날짜. 만 {@value #MINIMUM_AGE}세가 되는 날을
     * 그 달의 다음 달 1일로 올린다(이미 1일이면 그날) — 막힌 계정에 정확한 생년월일을 남기지 않기 위해서다.
     * 늦어져도 한 달 안이다.
     */
    public static LocalDate rejoinAllowedFrom(LocalDate birthDate) {
        LocalDate reachesMinimumAge = birthDate.plusYears(MINIMUM_AGE);
        if (reachesMinimumAge.getDayOfMonth() == 1) {
            return reachesMinimumAge;
        }
        return reachesMinimumAge.withDayOfMonth(1).plusMonths(1);
    }

    /** 오늘 기준으로 최소 연령을 충족하는지. */
    public static boolean meetsMinimumAge(LocalDate birthDate, LocalDate today) {
        return birthDate != null && ageOn(birthDate, today) >= MINIMUM_AGE;
    }
}
