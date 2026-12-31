package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.artistfestival.repository.ArtistFestivalRepository;
import com.feple.feple_backend.festival.dto.FestivalRequestDto;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.timetable.repository.TimetableRepository;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 페스티벌을 저장하기 전에 사람이 한 번 더 확인해야 할 입력. 막지는 않고, 관리자가 "확인했다"고 표시하면 저장한다.
 * 하루 공연이 한 달로 들어가거나 같은 공연이 두 번 등록된 일이 있어 둔다. 수정할 때는 새 기간 밖에 남는
 * 공연·출연일도 알린다.
 */
@Service
@RequiredArgsConstructor
public class FestivalEntryWarningService {

    /** 이 일수를 넘는 기간은 날짜를 잘못 넣었을 가능성이 커 확인받는다(대부분 1~3일, 두 주말에 걸쳐도 9일 안팎). */
    static final int LONG_PERIOD_DAYS = 10;
    private static final int MAX_DUPLICATES_SHOWN = 3;

    private final FestivalRepository festivalRepository;
    private final TimetableRepository timetableRepository;
    private final ArtistFestivalRepository artistFestivalRepository;

    /**
     * 확인받을 내용. excludeId는 수정 중인 페스티벌(자기 자신은 중복이 아니다)이며, 새로 등록할 때는 null이다.
     * 날짜가 비었거나 거꾸로면 다른 검증이 막으므로 여기서는 보지 않는다.
     */
    @Transactional(readOnly = true)
    public List<String> warningsFor(FestivalRequestDto dto, Long excludeId) {
        LocalDate start = dto.getStartDate();
        LocalDate end = dto.getEndDate();
        if (start == null || end == null || end.isBefore(start)) return List.of();
        List<String> warnings = new ArrayList<>();
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > LONG_PERIOD_DAYS) {
            warnings.add("기간이 " + days + "일입니다(" + start + " ~ " + end + "). 하루·이틀 공연이라면 시작일과 종료일을 다시 확인해주세요.");
        }
        duplicateWarning(dto, start, end, excludeId).ifPresent(warnings::add);
        if (excludeId != null) {
            outsidePeriodWarning(excludeId, start, end).ifPresent(warnings::add);
        }
        return warnings;
    }

    // 기간을 줄이거나 옮기면 그 밖에 남은 공연·출연일은 앱에 보이지 않는다(날짜 탭을 기간으로 그린다)
    private Optional<String> outsidePeriodWarning(Long festivalId, LocalDate start, LocalDate end) {
        long entries = timetableRepository.countOutsidePeriod(festivalId, start, end);
        long days = artistFestivalRepository.countPerformanceDaysOutsidePeriod(festivalId, start, end);
        if (entries == 0 && days == 0) return Optional.empty();
        return Optional.of("새 기간(" + start + " ~ " + end + ") 밖에 타임테이블 공연 " + entries + "건, 아티스트 출연일 "
                + days + "건이 남습니다. 앱은 기간 안의 날짜만 보여 주므로 이 공연은 보이지 않습니다. "
                + "저장한 뒤 타임테이블·라인업에서 날짜를 옮기거나 지워주세요.");
    }

    // 제목이 같고(띄어쓰기·대소문자·기호 무시) 기간이 겹치는 페스티벌. 휴지통에 있는 것은 보지 않는다.
    private Optional<String> duplicateWarning(FestivalRequestDto dto, LocalDate start, LocalDate end,
                                                         Long excludeId) {
        String title = normalizeTitle(dto.getTitle());
        if (title.isEmpty()) return Optional.empty();
        List<Festival> duplicates = festivalRepository.findActiveOverlapping(start, end).stream()
                .filter(festival -> !Objects.equals(festival.getId(), excludeId))
                .filter(festival -> normalizeTitle(festival.getTitle()).equals(title))
                .toList();
        if (duplicates.isEmpty()) return Optional.empty();
        String described = duplicates.stream().limit(MAX_DUPLICATES_SHOWN)
                .map(festival -> "'" + festival.getTitle() + "' (" + festival.getStartDate() + " ~ "
                        + festival.getEndDate() + ", ID " + festival.getId() + ")")
                .reduce((a, b) -> a + ", " + b).orElse("");
        return Optional.of("같은 제목의 페스티벌이 겹치는 기간에 이미 있습니다: " + described
                + ". 같은 공연이면 저장하지 말고 기존 페스티벌을 수정해주세요.");
    }

    static String normalizeTitle(String title) {
        if (title == null) return "";
        return Normalizer.normalize(title, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
