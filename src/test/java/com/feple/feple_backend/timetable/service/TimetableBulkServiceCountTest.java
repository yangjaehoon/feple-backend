package com.feple.feple_backend.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.feple.feple_backend.artistcandidate.service.ArtistCandidateService;
import com.feple.feple_backend.timetable.dto.TimetableEntryResponseDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// TimetableBulkServiceTest의 공통 준비(페스티벌·스테이지 스텁)가 필요 없는 저장 확인용 건수만 따로 확인한다
@ExtendWith(MockitoExtension.class)
class TimetableBulkServiceCountTest {

    @Mock TimetableService timetableService;
    @Mock ArtistCandidateService artistCandidateService;
    @InjectMocks TimetableBulkService service;

    @Test
    void 저장_확인용_건수는_공연과_후보_출연_기록을_센다() {
        given(timetableService.getEntries(8L)).willReturn(List.of(mock(TimetableEntryResponseDto.class)));
        given(artistCandidateService.countAppearancesInFestival(8L)).willReturn(2);

        assertThat(service.countEntries(8L)).isEqualTo(3);
    }
}
