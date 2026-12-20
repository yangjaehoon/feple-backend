package com.feple.feple_backend.artistfestival.dto;

import com.feple.feple_backend.festival.entity.EventType;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ArtistScheduleResponseDto {
    private Long festivalId;
    private String title;
    private String description;
    private String location;
    private LocalDate startDate;
    private LocalDate endDate;
    /** 실제 출연일(이른 날짜순). 날짜 미정이면 빈 목록이고 startDate/endDate는 페스티벌 기간이다. */
    private List<LocalDate> performanceDates;
    private String posterUrl;
    private EventType eventType;
    private List<CoArtistInfo> coArtists;

    @Getter
    @Builder
    public static class CoArtistInfo {
        private Long artistId;
        private String artistName;
        private String artistNameEn;
        private String profileImageUrl;
    }
}
