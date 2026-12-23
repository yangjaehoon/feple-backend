package com.feple.feple_backend.festival.dto;

import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.festival.entity.AgeRestriction;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.entity.Region;
import com.feple.feple_backend.global.MusicGenre;
import com.feple.feple_backend.global.ValidLatitude;
import com.feple.feple_backend.global.ValidLongitude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FestivalRequestDto {
    @NotBlank(message = "페스티벌 제목은 필수입니다.")
    @Size(max = 200, message = "페스티벌 제목은 200자 이하로 입력해주세요.")
    private String title;

    @Size(max = 255, message = "페스티벌 영문 제목은 255자 이하로 입력해주세요.")
    private String titleEn;

    @NotBlank(message = "페스티벌 설명은 필수입니다.")
    @Size(max = 1000, message = "페스티벌 설명은 1000자 이하로 입력해주세요.")
    private String description;
    @NotBlank(message = "페스티벌 장소는 필수입니다.")
    @Size(max = 255, message = "페스티벌 장소는 255자 이하로 입력해주세요.")
    private String location;
    @NotNull(message = "시작일은 필수입니다.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(message = "종료일은 필수입니다.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
    private String posterKey;

    private List<ArtistRequestDto> artists;

    private List<MusicGenre> genres;
    private Region region;
    private AgeRestriction ageRestriction;
    @ValidLatitude
    private Double latitude;
    @ValidLongitude
    private Double longitude;

    /** 수정 트랜잭션 안에서 읽은 현재 값. 포스터는 업로드로만 바뀌므로 담지 않는다. */
    public static FestivalRequestDto from(Festival src) {
        return FestivalRequestDto.builder()
                .title(src.getTitle())
                .titleEn(src.getTitleEn())
                .description(src.getDescription())
                .location(src.getLocation())
                .startDate(src.getStartDate())
                .endDate(src.getEndDate())
                .region(src.getRegion())
                .ageRestriction(src.getAgeRestriction())
                .genres(new ArrayList<>(src.getGenres()))
                .latitude(src.getLatitude())
                .longitude(src.getLongitude())
                .build();
    }

    public static FestivalRequestDto from(FestivalResponseDto src) {
        return FestivalRequestDto.builder()
                .title(src.getTitle())
                .titleEn(src.getTitleEn())
                .description(src.getDescription())
                .location(src.getLocation())
                .startDate(src.getStartDate())
                .endDate(src.getEndDate())
                .region(src.getRegion())
                .ageRestriction(src.getAgeRestriction())
                .genres(src.getGenres())
                .latitude(src.getLatitude())
                .longitude(src.getLongitude())
                .build();
    }
}
