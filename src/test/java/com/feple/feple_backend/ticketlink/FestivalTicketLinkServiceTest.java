package com.feple.feple_backend.ticketlink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.ticketlink.dto.TicketLinkRequestDto;
import com.feple.feple_backend.ticketlink.entity.FestivalTicketLink;
import com.feple.feple_backend.ticketlink.repository.FestivalTicketLinkRepository;
import com.feple.feple_backend.ticketlink.service.FestivalTicketLinkService;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FestivalTicketLinkServiceTest {

    @Mock FestivalTicketLinkRepository ticketLinkRepository;
    @Mock FestivalRepository festivalRepository;

    @InjectMocks FestivalTicketLinkService ticketLinkService;

    @Test
    void createTicketLink_페스티벌_없거나_삭제됐으면_예외() {
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.empty());

        TicketLinkRequestDto dto = TicketLinkRequestDto.builder()
                .label("인터파크")
                .url("https://tickets.interpark.com/example")
                .build();

        assertThatThrownBy(() -> ticketLinkService.createTicketLink(1L, dto))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void createTicketLink_휴지통에_있는_페스티벌이면_예외() {
        Festival festival = Festival.builder().id(1L).title("락페").build();
        festival.softDelete();
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.of(festival));

        TicketLinkRequestDto dto = TicketLinkRequestDto.builder().url("https://tickets.example/a").build();

        assertThatThrownBy(() -> ticketLinkService.createTicketLink(1L, dto))
                .isInstanceOf(NoSuchElementException.class);
        then(ticketLinkRepository).should(never()).save(any());
    }

    @Test
    void createTicketLink_이미_등록된_링크면_http와_도메인_대소문자_끝_슬래시를_무시하고_거부한다() {
        Festival festival = Festival.builder().id(1L).title("락페").build();
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.of(festival));
        given(ticketLinkRepository.findByFestivalId(1L)).willReturn(List.of(FestivalTicketLink.builder()
                .festival(festival).label("인터파크").url("https://Tickets.Example/goods/123").build()));

        TicketLinkRequestDto dto = TicketLinkRequestDto.builder().url(" http://tickets.example/goods/123/ ").build();

        assertThatThrownBy(() -> ticketLinkService.createTicketLink(1L, dto))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("이미 등록된 링크", "인터파크");
        then(ticketLinkRepository).should(never()).save(any());
    }

    @Test
    void createTicketLink_경로나_쿼리가_다르면_다른_링크로_추가한다() {
        Festival festival = Festival.builder().id(1L).title("락페").build();
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.of(festival));
        given(ticketLinkRepository.findByFestivalId(1L)).willReturn(List.of(FestivalTicketLink.builder()
                .festival(festival).url("https://tickets.example/goods/123?day=1").build()));
        given(ticketLinkRepository.save(any(FestivalTicketLink.class))).willAnswer(invocation -> invocation.getArgument(0));

        ticketLinkService.createTicketLink(1L,
                TicketLinkRequestDto.builder().url("https://tickets.example/goods/123?day=2").build());
        ticketLinkService.createTicketLink(1L,
                TicketLinkRequestDto.builder().url("https://tickets.example/Goods/123?day=1").build());

        then(ticketLinkRepository).should(times(2)).save(any(FestivalTicketLink.class));
    }

    @Test
    void createTicketLink_성공_링크_ID_반환() {
        Festival festival = mock(Festival.class);
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.of(festival));

        FestivalTicketLink savedLink = mock(FestivalTicketLink.class);
        given(savedLink.getId()).willReturn(5L);
        given(ticketLinkRepository.save(any(FestivalTicketLink.class))).willReturn(savedLink);

        TicketLinkRequestDto dto = TicketLinkRequestDto.builder()
                .label("인터파크")
                .url("https://tickets.interpark.com/example")
                .build();

        Long result = ticketLinkService.createTicketLink(1L, dto);

        assertThat(result).isEqualTo(5L);
    }

    @Test
    void createTicketLink_URL_앞뒤공백_제거후_저장() {
        Festival festival = mock(Festival.class);
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.of(festival));
        given(ticketLinkRepository.save(any(FestivalTicketLink.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        TicketLinkRequestDto dto = TicketLinkRequestDto.builder()
                .label("  인터파크  ")
                .url("  https://tickets.interpark.com/example  ")
                .build();

        ticketLinkService.createTicketLink(1L, dto);

        ArgumentCaptor<FestivalTicketLink> captor = ArgumentCaptor.forClass(FestivalTicketLink.class);
        then(ticketLinkRepository).should().save(captor.capture());
        assertThat(captor.getValue().getLabel()).isEqualTo("인터파크");
        assertThat(captor.getValue().getUrl()).isEqualTo("https://tickets.interpark.com/example");
    }

    @Test
    void createTicketLink_공백만_있는_label은_null로_저장() {
        Festival festival = mock(Festival.class);
        given(festivalRepository.findByIdForUpdate(1L)).willReturn(Optional.of(festival));
        given(ticketLinkRepository.save(any(FestivalTicketLink.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        TicketLinkRequestDto dto = TicketLinkRequestDto.builder()
                .label("   ")
                .url("https://tickets.interpark.com/example")
                .build();

        ticketLinkService.createTicketLink(1L, dto);

        ArgumentCaptor<FestivalTicketLink> captor = ArgumentCaptor.forClass(FestivalTicketLink.class);
        then(ticketLinkRepository).should().save(captor.capture());
        assertThat(captor.getValue().getLabel()).isNull();
    }

    @Test
    void deleteTicketLink_링크_없으면_예외() {
        given(ticketLinkRepository.findById(10L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> ticketLinkService.deleteTicketLink(1L, 10L))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void deleteTicketLink_다른_페스티벌_예외() {
        FestivalTicketLink link = mock(FestivalTicketLink.class);
        given(link.getFestivalId()).willReturn(99L);
        given(ticketLinkRepository.findById(10L)).willReturn(Optional.of(link));

        assertThatThrownBy(() -> ticketLinkService.deleteTicketLink(1L, 10L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("해당 페스티벌의 티켓 링크가 아닙니다.");
    }

    @Test
    void deleteTicketLink_성공() {
        FestivalTicketLink link = mock(FestivalTicketLink.class);
        given(link.getFestivalId()).willReturn(1L);
        given(ticketLinkRepository.findById(10L)).willReturn(Optional.of(link));

        ticketLinkService.deleteTicketLink(1L, 10L);

        then(ticketLinkRepository).should().delete(link);
    }

    @Test
    void getTicketLinks_페스티벌_링크_목록_반환() {
        FestivalTicketLink link = mock(FestivalTicketLink.class);
        given(link.getLabel()).willReturn("예스24");
        given(link.getUrl()).willReturn("https://ticket.yes24.com/example");
        given(ticketLinkRepository.findByFestivalId(1L)).willReturn(List.of(link));

        var result = ticketLinkService.getTicketLinks(1L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getLabel()).isEqualTo("예스24");
        assertThat(result.get(0).getUrl()).isEqualTo("https://ticket.yes24.com/example");
    }
}
