package com.feple.feple_backend.artist.song.service;

import com.feple.feple_backend.artist.song.dto.SaveSongDto;
import com.feple.feple_backend.artist.song.dto.SongResponseDto;
import com.feple.feple_backend.artist.song.dto.UpdateSongDto;
import com.feple.feple_backend.artist.song.dto.YoutubeVideoDto;

import java.util.List;
import java.util.Optional;

public interface SongAdminService {
    List<YoutubeVideoDto> searchYoutube(String artistName, String query);
    /** 등록 전 미리보기. 조회하지 못하면 이유를 담은 InvalidRequestException을 던진다. */
    YoutubeVideoDto previewVideo(String videoUrlOrId);
    SongResponseDto saveSong(Long artistId, SaveSongDto dto);
    /** saveSong과 달리 이미 등록된 곡이어도 예외를 던지지 않고 빈 값을 반환한다 — 곡 신청 승인처럼
     *  중복이 실패로 취급되면 안 되는 호출부(SongRequestServiceImpl)를 위한 것. */
    Optional<SongResponseDto> saveSongIfAbsent(Long artistId, SaveSongDto dto);
    /** 제목을 바꾸고, 영상 주소를 함께 보냈으면 그 영상으로 바꾼다. 셋리스트 기록은 곡에 붙어 있어 그대로 남는다. */
    void updateSong(Long artistId, Long songId, UpdateSongDto dto);
    void deleteSong(Long artistId, Long songId);
}
