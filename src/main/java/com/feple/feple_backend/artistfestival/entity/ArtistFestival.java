package com.feple.feple_backend.artistfestival.entity;


import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.festival.entity.EventType;
import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.global.MusicGenre;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

//artist와 festival 사이에 중간 엔티티
@Entity
@Getter
@NoArgsConstructor(access= AccessLevel.PROTECTED)
@Table(name = "artist_festival",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_af_artist_festival", columnNames = {"artist_id", "festival_id"})
    },
    indexes = {
        @Index(name = "idx_af_artist_id", columnList = "artist_id"),
        @Index(name = "idx_af_festival_id", columnList = "festival_id")
    }
)
public class ArtistFestival {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "artist_id", nullable = false)
    private Artist artist;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "festival_id", nullable = false)
    private Festival festival;

    private Integer lineupOrder;

    // 출연일이 정해지지 않은 동안만 쓰는 스테이지 — 출연일이 생기면 날짜별 스테이지(days)가 대신한다.
    private String stageName;

    @OneToMany(mappedBy = "artistFestival", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ArtistFestivalDay> days = new ArrayList<>();

    @Builder
    public ArtistFestival(Artist artist, Festival festival,
                          Integer lineupOrder, String stageName) {
        this.artist = artist;
        this.festival = festival;
        this.lineupOrder = lineupOrder;
        this.stageName = stageName;
    }

    public Long getArtistId() { return artist.getId(); }
    public String getArtistName()   { return artist.getName(); }
    public String getArtistNameEn() { return artist.getNameEn(); }
    public String getArtistGenreDisplayName() {
        if (artist.getGenres() == null || artist.getGenres().isEmpty()) return null;
        return artist.getGenres().stream()
                .map(MusicGenre::getDisplayName)
                .collect(Collectors.joining(", "));
    }
    public String getArtistProfileImageKey() { return artist.getProfileImageKey(); }
    /** 아티스트나 페스티벌이 휴지통에 있는지 */
    public boolean isArtistOrFestivalDeleted() { return artist.isDeleted() || festival.isDeleted(); }
    public Long getFestivalId() { return festival.getId(); }
    public String getFestivalTitle() { return festival.getTitle(); }
    public String getFestivalDescription() { return festival.getDescription(); }
    public String getFestivalLocation() { return festival.getLocation(); }
    public String getFestivalPosterKey() { return festival.getPosterKey(); }
    public EventType getFestivalEventType() { return festival.getEventType(); }
    public LocalDate getFestivalStartDate() { return festival.getStartDate(); }
    public LocalDate getFestivalEndDate() { return festival.getEndDate(); }

    /** 출연일을 이른 날짜순으로 반환한다. 날짜 미정이면 빈 목록. */
    public List<LocalDate> getPerformanceDates() {
        return days.stream().map(ArtistFestivalDay::getPerformanceDate).sorted().toList();
    }

    /**
     * 아직 등록되지 않은 날짜만 추가한다. 이미 있는 날짜의 스테이지는 건드리지 않는다.
     * 날짜 미정이던 아티스트라면 미리 지정해 둔 스테이지를 새 출연일로 이어받는다.
     */
    public void addMissingDays(List<LocalDate> dates) {
        String undatedStage = days.isEmpty() ? stageName : null;
        dates.stream()
                .filter(date -> findDay(date).isEmpty())
                .forEach(date -> upsertDay(date, undatedStage, false));
    }

    /**
     * 타임테이블 항목의 날짜·스테이지를 출연일에 반영한다. 다른 날짜의 출연일은 유지한다.
     * previousDate가 있으면 그 날짜에서 옮겨온 것이므로 원래 날짜를 지운다 — 단, 옮겨간 날짜가 이미
     * 등록돼 있고 원래 날짜도 관리자가 직접 등록한 것이면 별도의 출연일이므로 남겨둔다.
     */
    public void registerDay(LineupUpdate lineup) {
        Optional<ArtistFestivalDay> registered = findDay(lineup.date());
        Optional<ArtistFestivalDay> movedFrom = findDay(lineup.previousDate());
        Optional<ArtistFestivalDay> source = registered.or(() -> movedFrom);
        // 타임테이블에 스테이지가 없으면 관리자가 지정해 둔 스테이지를 지우지 않는다
        String resolvedStage = lineup.stageName() != null
                ? lineup.stageName()
                : source.map(ArtistFestivalDay::getStageName).orElse(null);
        movedFrom.filter(day -> registered.isEmpty() || day.isFromTimetable()).ifPresent(days::remove);
        upsertDay(lineup.date(), resolvedStage, source.map(ArtistFestivalDay::isFromTimetable).orElse(true));
    }

    /** 그 날짜의 타임테이블 항목이 모두 사라졌을 때, 타임테이블로 자동 등록된 출연일이면 지운다. */
    public void unregisterTimetableDay(LocalDate date) {
        findDay(date).filter(ArtistFestivalDay::isFromTimetable).ifPresent(days::remove);
    }

    /** 출연일 전체를 교체한다. 날짜가 하나도 없으면 첫 스테이지만 "날짜 미정" 스테이지로 남긴다. */
    public void replaceDays(List<LineupUpdate> lineups) {
        List<LineupUpdate> dated = lineups.stream().filter(lineup -> lineup.date() != null).toList();
        Set<LocalDate> dates = dated.stream().map(LineupUpdate::date).collect(Collectors.toSet());
        // 행을 바꾸기 전 상태로 미리 떠 둔다 — 두 날짜를 맞바꿔도 자동 등록 여부가 날짜를 따라간다
        Map<LocalDate, Boolean> fromTimetableByDate = days.stream()
                .collect(Collectors.toMap(ArtistFestivalDay::getPerformanceDate, ArtistFestivalDay::isFromTimetable));
        days.removeIf(day -> !dates.contains(day.getPerformanceDate()));
        dated.forEach(lineup -> upsertDay(lineup.date(), lineup.stageName(),
                // 원래 날짜가 출연일에 없었다면 타임테이블에만 있던 날짜다
                lineup.previousDate() != null && fromTimetableByDate.getOrDefault(lineup.previousDate(), true)));
        if (dated.isEmpty()) {
            this.stageName = lineups.isEmpty() ? null : lineups.get(0).stageName();
        }
    }

    private void upsertDay(LocalDate date, String dayStageName, boolean fromTimetable) {
        findDay(date).ifPresentOrElse(
                day -> day.update(dayStageName, fromTimetable),
                () -> days.add(new ArtistFestivalDay(this, date, dayStageName, fromTimetable)));
        this.stageName = null;
    }

    private Optional<ArtistFestivalDay> findDay(LocalDate date) {
        return days.stream().filter(day -> day.getPerformanceDate().equals(date)).findFirst();
    }
}
