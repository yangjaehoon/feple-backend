package com.feple.feple_backend.artist.dto;

import com.feple.feple_backend.global.MusicGenre;

/** @param gap 채워야 할 정보가 남은 아티스트만 볼 때의 조건. 전체를 볼 때는 null */
public record ArtistAdminListQuery(
        String sort,
        String keyword,
        MusicGenre genre,
        ArtistDataGap gap,
        int page
) {
    public ArtistAdminListQuery(String sort, String keyword, MusicGenre genre, int page) {
        this(sort, keyword, genre, null, page);
    }
}
