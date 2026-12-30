package com.feple.feple_backend.festival.entity;

// 선언 순서 = 관리자 페이지 선택지 순서(AgeRestriction.values()). 나이순을 유지할 것.
// DB에는 이름 문자열로 저장되므로(EnumType.STRING, festival.age_restriction VARCHAR(20))
// 중간에 끼워 넣어도 기존 데이터는 영향 없다. 값을 늘리면 프론트의
// kAgeRestrictionOptions·ageI18nKey·ageDisplayColor와 번역(age_*)도 함께 추가할 것.
public enum AgeRestriction {
    ALL_AGES("전 연령"),
    AGE_7("만 7세 이상"),
    AGE_8("만 8세 이상"),
    AGE_12("만 12세 이상"),
    AGE_14("만 14세 이상"),
    AGE_15("만 15세 이상"),
    AGE_19("만 19세 이상");

    private final String displayName;

    AgeRestriction(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
