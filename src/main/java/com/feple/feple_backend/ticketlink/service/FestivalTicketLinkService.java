package com.feple.feple_backend.ticketlink.service;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.global.exception.ResourceNotFoundException;
import com.feple.feple_backend.ticketlink.dto.TicketLinkRequestDto;
import com.feple.feple_backend.ticketlink.dto.TicketLinkResponseDto;
import com.feple.feple_backend.ticketlink.entity.FestivalTicketLink;
import com.feple.feple_backend.ticketlink.repository.FestivalTicketLinkRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FestivalTicketLinkService {

    private final FestivalTicketLinkRepository ticketLinkRepository;
    private final FestivalRepository festivalRepository;

    @Transactional(readOnly = true)
    public List<TicketLinkResponseDto> getTicketLinks(Long festivalId) {
        return ticketLinkRepository.findByFestivalId(festivalId).stream()
                .map(TicketLinkResponseDto::from)
                .toList();
    }

    @Transactional
    public Long createTicketLink(Long festivalId, TicketLinkRequestDto dto) {
        // 페스티벌 행을 잠가 같은 링크를 동시에 두 번 추가해도 뒤 요청이 앞 요청의 링크를 보고 거부한다.
        // 삭제된(휴지통) 페스티벌에는 새 링크를 만들 수 없다 — 다른 관리자가 방금
        // 삭제한 페스티벌의 등록 폼이 아직 열려 있는 경우를 막는다
        Festival festival = EntityLoader.getOrThrow(festivalRepository::findByIdForUpdate, festivalId, "페스티벌");
        if (festival.isDeleted()) {
            throw ResourceNotFoundException.of("페스티벌", festivalId);
        }
        String url = dto.getUrl().trim();
        requireNotRegistered(festivalId, url);
        FestivalTicketLink link = FestivalTicketLink.builder()
                .festival(festival)
                .label(trimToNull(dto.getLabel()))
                .url(url)
                .build();
        return ticketLinkRepository.save(link).getId();
    }

    // 한 번에 입력과 같은 기준(TicketLinkUrl)으로 이미 등록된 링크인지 본다
    private void requireNotRegistered(Long festivalId, String url) {
        String key = TicketLinkUrl.key(url);
        ticketLinkRepository.findByFestivalId(festivalId).stream()
                .filter(link -> TicketLinkUrl.key(link.getUrl()).equals(key)).findFirst()
                .ifPresent(link -> {
                    throw new InvalidRequestException("이미 등록된 링크입니다: "
                            + (link.getLabel() != null ? link.getLabel() + " · " : "") + link.getUrl());
                });
    }

    // 링크 이름을 비워두고 제출하면 폼은 null이 아니라 빈 문자열을 보낸다 — null로
    // 정규화해둬야 관리자 화면/앱 양쪽에서 "이름 없음" 처리(?: '-' 등)가 일관되게 동작한다.
    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Transactional
    public void deleteTicketLink(Long festivalId, Long ticketLinkId) {
        FestivalTicketLink link = EntityLoader.getOrThrow(ticketLinkRepository::findById, ticketLinkId, "티켓 링크");
        EntityLoader.requireBelongsToFestival(festivalId, link.getFestivalId(), "티켓 링크가");
        ticketLinkRepository.delete(link);
    }
}
