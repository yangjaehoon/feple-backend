package com.feple.feple_backend.festival.service;

import com.feple.feple_backend.festival.dto.FestivalEdit;
import com.feple.feple_backend.festival.dto.FestivalRequestDto;
import com.feple.feple_backend.festival.dto.FestivalResponseDto;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.web.multipart.MultipartFile;

public interface FestivalAdminService {
    Long createFestival(FestivalRequestDto dto);
    List<FestivalResponseDto> getAllFestivalsForAdmin();
    List<FestivalResponseDto> getAllActiveFestivalsForAdmin();

    /**
     * 휴지통을 뺀 모든 페스티벌(시작일 최신순). getAllFestivalsForAdmin과 달리 건수 제한이 없어
     * 관리자 목록의 필터·상태별 건수·빠진 정보가 오래된 페스티벌까지 빠짐없이 센다.
     */
    List<FestivalResponseDto> getEveryFestivalForAdmin();
    FestivalResponseDto getFestival(Long festivalId);
    /** 보낸 칸만 바꾼다(FestivalEdit 참고). */
    void updateFestival(Long festivalId, FestivalEdit edit);
    void deleteFestival(Long festivalId);
    Page<FestivalResponseDto> getFestivalsAdminPage(String keyword, int page, int size);
    String uploadPosterFile(MultipartFile file, LocalDate startDate) throws IOException;
    long getTotalCount();
    void restoreFestival(Long festivalId);
    List<FestivalResponseDto> getDeletedFestivals();
}
