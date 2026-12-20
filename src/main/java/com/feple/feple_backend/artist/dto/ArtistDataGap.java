package com.feple.feple_backend.artist.dto;

/** 관리자 아티스트 목록에서 채워야 할 정보가 남은 아티스트만 골라 보는 필터 */
public enum ArtistDataGap {
    NO_IMAGE("이미지 없음"),
    NO_SONGS("곡 0개"),
    NO_SETLIST("셋리스트 없는 출연 있음"),
    NEEDS_REVIEW("검수 필요");

    private final String label;

    ArtistDataGap(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
