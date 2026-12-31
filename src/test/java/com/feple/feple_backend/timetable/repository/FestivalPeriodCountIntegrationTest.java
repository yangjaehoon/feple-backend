package com.feple.feple_backend.timetable.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.artistfestival.entity.ArtistFestival;
import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.timetable.entity.TimetableEntry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 페스티벌 기간 수정 전 확인 경고가 쓰는 "기간 밖" 건수 쿼리를 실제 DB로 검증한다. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FestivalPeriodCountIntegrationTest {

    private static final LocalDate AUG_1 = LocalDate.of(2026, 8, 1);
    private static final LocalDate AUG_2 = LocalDate.of(2026, 8, 2);
    private static final LocalDate AUG_3 = LocalDate.of(2026, 8, 3);
    private static final LocalDate AUG_4 = LocalDate.of(2026, 8, 4);

    @Autowired TimetableRepository timetableRepository;
    @Autowired ArtistFestivalRepository artistFestivalRepository;
    @Autowired FestivalRepository festivalRepository;
    @Autowired ArtistRepository artistRepository;
    @PersistenceContext EntityManager em;

    @MockitoBean FileStorageService fileStorageService;

    @Test
    void 새_기간_밖_공연과_출연일만_센다() {
        Festival festival = festivalRepository.save(Festival.builder().title("기간 확인").startDate(AUG_1).endDate(AUG_4).build());
        Festival other = festivalRepository.save(Festival.builder().title("다른 페스티벌").startDate(AUG_1).endDate(AUG_4).build());
        for (LocalDate date : List.of(AUG_1, AUG_2, AUG_3, AUG_4)) {
            timetableRepository.save(entry(festival, date));
        }
        timetableRepository.save(entry(other, AUG_1));

        Artist active = artistRepository.save(Artist.builder().name("남은 아티스트").build());
        Artist trashed = artistRepository.save(Artist.builder().name("지운 아티스트").build());
        trashed.softDelete();
        lineup(festival, active, AUG_1, AUG_3);
        lineup(festival, trashed, AUG_4);
        em.flush();
        em.clear();

        // 기간을 8/2~8/3으로 줄이면 공연은 8/1·8/4, 출연일은 남은 아티스트의 8/1만 밖에 남는다(휴지통 아티스트 제외)
        assertThat(timetableRepository.countOutsidePeriod(festival.getId(), AUG_2, AUG_3)).isEqualTo(2);
        assertThat(artistFestivalRepository.countPerformanceDaysOutsidePeriod(festival.getId(), AUG_2, AUG_3)).isEqualTo(1);
        assertThat(timetableRepository.countOutsidePeriod(festival.getId(), AUG_1, AUG_4)).isZero();
    }

    private static TimetableEntry entry(Festival festival, LocalDate date) {
        return TimetableEntry.builder().festival(festival).artistName("공연").stageName("메인")
                .festivalDate(date).startTime(LocalTime.of(19, 0)).endTime(LocalTime.of(20, 0)).build();
    }

    private void lineup(Festival festival, Artist artist, LocalDate... dates) {
        ArtistFestival lineup = ArtistFestival.builder().festival(festival).artist(artist).build();
        lineup.addMissingDays(List.of(dates));
        artistFestivalRepository.save(lineup);
    }
}
