package com.feple.feple_backend.artist.service;

import com.feple.feple_backend.artist.dto.ArtistAdminListQuery;
import com.feple.feple_backend.artist.dto.ArtistRequestDto;
import com.feple.feple_backend.artist.dto.ArtistResponseDto;
import java.io.IOException;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.web.multipart.MultipartFile;

public interface ArtistAdminService {
    Long createArtist(ArtistRequestDto dto);
    List<ArtistResponseDto> getAllArtistsSortedByName();
    /** CSV 내보내기 전용 — 다른 4개 exporter와 동일하게 상한을 둔다. */
    List<ArtistResponseDto> getArtistsForExport();
    Page<ArtistResponseDto> getAdminArtistList(ArtistAdminListQuery query);
    ArtistRequestDto getArtistForEdit(Long id);
    void updateArtist(Long id, ArtistRequestDto dto);
    /** 이름·영문명·별명에 아직 없는 표기만 별명으로 더한다 */
    void addAliases(Long id, List<String> names);

    /** 등록하려는 이름·영문명·별명이 이미 등록된 아티스트의 이름·영문명·별명과 겹치는 아티스트 */
    List<ArtistResponseDto> findDuplicates(ArtistRequestDto dto);
    List<ArtistResponseDto> getTopArtists(int limit);
    void updateArtistPhoto(Long id, String imageKey);
    String uploadProfile(MultipartFile file, String artistName) throws IOException;
    void deleteArtist(Long id);
    long getTotalCount();
    void restoreArtist(Long id);
    List<ArtistResponseDto> getDeletedArtists();
}
