package com.feple.feple_backend.artistcandidate.entity;

import com.feple.feple_backend.artist.ArtistNameMatcher;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 아티스트 DB에 아직 없는 팀. 출연 기록을 쌓아 두었다가 서로 다른 페스티벌에
 * {@link #READY_FESTIVAL_COUNT}회 이상 나오면 정식 아티스트로 등록한다.
 */
@Entity
@Table(name = "artist_candidate")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArtistCandidate {

    /** 이 수 이상의 서로 다른 페스티벌에 나오면 "등록 대기"로 강조한다 */
    public static final int READY_FESTIVAL_COUNT = 3;
    public static final int NAME_MAX_LENGTH = 200;
    public static final int ALIASES_MAX_LENGTH = 500;
    private static final String ALIAS_DELIMITER = ",";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    // 대소문자·띄어쓰기를 지운 이름(유니크). 후보는 CandidateAppearanceBatch가 원자적 upsert로 만든다.
    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String nameKey;

    @Column(length = NAME_MAX_LENGTH)
    private String nameEn;

    // 쉼표로 구분한 별명 — 아티스트 등록 폼에 그대로 옮겨 채운다
    @Column(length = ALIASES_MAX_LENGTH)
    private String aliases;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CandidateStatus status;

    private Long registeredArtistId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "candidate", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("performanceDate ASC, startTime ASC")
    private List<CandidateAppearance> appearances = new ArrayList<>();

    public static ArtistCandidate create(String name) {
        ArtistCandidate candidate = new ArtistCandidate();
        candidate.name = requireName(name);
        candidate.nameKey = keyOf(candidate.name);
        candidate.status = CandidateStatus.PENDING;
        return candidate;
    }

    /** 유니크 키로 쓰는 이름 — 대소문자·띄어쓰기를 무시한다 */
    public static String keyOf(String name) {
        return ArtistNameMatcher.normalize(name);
    }

    /** 이름이 비었거나 너무 길면 거부하고, 앞뒤 공백을 지운 이름을 돌려준다 */
    public static String requireName(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty()) {
            throw new InvalidRequestException("후보 이름을 입력해주세요.");
        }
        if (trimmed.length() > NAME_MAX_LENGTH) {
            throw new InvalidRequestException("후보 이름은 " + NAME_MAX_LENGTH + "자 이하여야 합니다: " + trimmed);
        }
        return trimmed;
    }

    public void updateNames(CandidateNames names) {
        this.name = requireName(names.name());
        this.nameKey = keyOf(name);
        this.nameEn = blankToNull(names.nameEn());
        if (nameEn != null && nameEn.length() > NAME_MAX_LENGTH) {
            throw new InvalidRequestException("영문명은 " + NAME_MAX_LENGTH + "자 이하여야 합니다.");
        }
        this.aliases = joinAliases(parseAliases(names.aliases()));
    }

    public List<String> getAliasList() {
        return parseAliases(aliases);
    }

    /** 이름·영문명·별명 — 입력된 이름을 이 후보와 비교할 때와, 아티스트에 별명으로 옮길 때 쓴다 */
    public List<String> allNames() {
        return Stream.concat(Stream.of(name, nameEn), getAliasList().stream())
                .filter(Objects::nonNull).filter(text -> !text.isBlank()).distinct().toList();
    }

    /** 대소문자·띄어쓰기를 무시하고 이름·영문명·별명 중 하나가 같은지 */
    public boolean hasName(String text) {
        String normalized = ArtistNameMatcher.normalize(text);
        return !normalized.isEmpty()
                && allNames().stream().anyMatch(own -> ArtistNameMatcher.normalize(own).equals(normalized));
    }

    public boolean hasAppearance(AppearanceSlot slot) {
        return appearances.stream().anyMatch(appearance -> appearance.slot().equals(slot));
    }

    public void addAppearance(CandidateAppearance appearance) {
        appearance.attachTo(this);
        appearances.add(appearance);
    }

    public void removeAppearance(Long appearanceId) {
        boolean removed = appearances.removeIf(appearance -> appearance.getId().equals(appearanceId));
        if (!removed) {
            throw new InvalidRequestException("이 후보의 출연 기록이 아닙니다.");
        }
    }

    /** 서로 다른 페스티벌 수 — 같은 페스티벌에 여러 날 나와도 1회다 */
    public int getFestivalCount() {
        return (int) appearances.stream().map(CandidateAppearance::getFestivalId).distinct().count();
    }

    public int getAppearanceCount() {
        return appearances.size();
    }

    public LocalDate getLatestPerformanceDate() {
        return appearances.stream().map(CandidateAppearance::getPerformanceDate).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
    }

    /** 등록 대기 — 아직 후보이고 서로 다른 페스티벌에 기준 횟수 이상 나왔다 */
    public boolean isReadyToRegister() {
        return status == CandidateStatus.PENDING && getFestivalCount() >= READY_FESTIVAL_COUNT;
    }

    public boolean isRegistered() {
        return status == CandidateStatus.REGISTERED;
    }

    public void markRegistered(Long artistId) {
        requireNotRegistered();
        this.status = CandidateStatus.REGISTERED;
        this.registeredArtistId = artistId;
    }

    public void ignore() {
        requireNotRegistered();
        this.status = CandidateStatus.IGNORED;
    }

    public void restorePending() {
        requireNotRegistered();
        this.status = CandidateStatus.PENDING;
    }

    public void requireNotRegistered() {
        if (isRegistered()) {
            throw new InvalidRequestException("이미 아티스트로 등록된 후보입니다: " + name);
        }
    }

    /**
     * 표기만 다른 같은 팀을 이 후보로 합친다. other의 이름들은 별명으로 남기고, 출연 기록은 이 후보에
     * 없는 것만 복사한다. 합친 뒤 other는 지워야 한다 — 기록을 옮기지 않고 복사하는 것은, orphanRemoval이
     * 걸린 컬렉션에서 빼낸 행은 다른 후보에 붙여도 flush 때 지워지기 때문이다.
     */
    public void absorb(ArtistCandidate other) {
        if (other == this || (id != null && id.equals(other.id))) {
            throw new InvalidRequestException("같은 후보끼리는 합칠 수 없습니다.");
        }
        requireNotRegistered();
        other.requireNotRegistered();
        addAliases(other.allNames());
        other.appearances.stream().filter(appearance -> !hasAppearance(appearance.slot()))
                .map(CandidateAppearance::copy).toList()
                .forEach(this::addAppearance);
    }

    // 이미 이름·영문명·별명에 있는 표기는 다시 넣지 않는다. 별명은 쉼표로 구분해 저장하므로 쉼표가 든 이름은
    // 별명이 되면 두 개로 쪼개진다 — 그런 이름은 넣지 않는다.
    private void addAliases(List<String> names) {
        List<String> merged = new ArrayList<>(getAliasList());
        names.stream().filter(candidateName -> !candidateName.contains(ALIAS_DELIMITER))
                .filter(candidateName -> !hasName(candidateName)).forEach(merged::add);
        this.aliases = joinAliases(merged);
    }

    private static List<String> parseAliases(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(ALIAS_DELIMITER)).map(String::strip)
                .filter(alias -> !alias.isEmpty()).distinct().toList();
    }

    private static String joinAliases(List<String> aliases) {
        if (aliases.isEmpty()) return null;
        String joined = String.join(ALIAS_DELIMITER + " ", aliases);
        if (joined.length() > ALIASES_MAX_LENGTH) {
            throw new InvalidRequestException("별명은 " + ALIASES_MAX_LENGTH + "자 이하여야 합니다.");
        }
        return joined;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
