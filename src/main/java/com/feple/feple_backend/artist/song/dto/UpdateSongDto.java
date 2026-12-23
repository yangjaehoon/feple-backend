package com.feple.feple_backend.artist.song.dto;

import com.feple.feple_backend.global.ValidationMessages;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 관리자 곡 수정. videoUrl은 영상을 바꿀 때만 보낸다 — 비우면 지금 영상을 유지한다. */
@Getter
@Setter
public class UpdateSongDto {
    @NotBlank(message = ValidationMessages.SONG_TITLE_REQUIRED)
    @Size(max = 200, message = "곡 제목은 200자 이하로 입력해주세요.")
    private String title;
    @Size(max = 500, message = "YouTube 주소는 500자 이하로 입력해주세요.")
    private String videoUrl;

    public boolean hasVideoUrl() {
        return videoUrl != null && !videoUrl.isBlank();
    }
}
