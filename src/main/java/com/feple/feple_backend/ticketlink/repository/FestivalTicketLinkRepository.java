package com.feple.feple_backend.ticketlink.repository;

import com.feple.feple_backend.ticketlink.entity.FestivalTicketLink;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FestivalTicketLinkRepository extends JpaRepository<FestivalTicketLink, Long> {

    // 관리자 페스티벌 목록의 "예매 링크 없음" 필터
    @Query("SELECT DISTINCT l.festival.id FROM FestivalTicketLink l")
    Set<Long> findFestivalIdsWithLinks();

    @Query("SELECT t FROM FestivalTicketLink t WHERE t.festival.id = :festivalId ORDER BY t.id")
    List<FestivalTicketLink> findByFestivalId(@Param("festivalId") Long festivalId);
}
