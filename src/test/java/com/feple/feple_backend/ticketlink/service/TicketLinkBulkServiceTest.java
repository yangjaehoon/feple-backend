package com.feple.feple_backend.ticketlink.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.times;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.bulk.BulkResult;
import com.feple.feple_backend.global.bulk.BulkResult.Status;
import com.feple.feple_backend.global.exception.InvalidRequestException;
import com.feple.feple_backend.ticketlink.entity.FestivalTicketLink;
import com.feple.feple_backend.ticketlink.repository.FestivalTicketLinkRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TicketLinkBulkServiceTest {

    @Mock FestivalRepository festivalRepository;
    @Mock FestivalTicketLinkRepository ticketLinkRepository;
    @Captor ArgumentCaptor<FestivalTicketLink> saved;
    @InjectMocks TicketLinkBulkService service;

    private final Festival festival = Festival.builder().id(7L).title("락페").build();

    @Test
    void 이름과_URL을_줄마다_추가하고_이미_있는_URL과_같은_입력의_중복은_건너뛴다() {
        given(festivalRepository.findByIdForUpdate(7L)).willReturn(Optional.of(festival));
        given(ticketLinkRepository.findByFestivalId(7L)).willReturn(List.of(
                FestivalTicketLink.builder().festival(festival).url("https://old.example").build()));

        BulkResult result = service.addLinks(7L, String.join("\n",
                "이름, URL",
                "인터파크, https://tickets.example/a?x=1,2",
                "https://melon.example/b",
                "YES24\thttps://old.example",
                "중복, https://melon.example/b",
                "링크 없음"));

        assertThat(result.rows()).extracting(BulkResult.Row::status).containsExactly(
                Status.ADDED, Status.ADDED, Status.SKIPPED, Status.SKIPPED, Status.FAILED);
        then(ticketLinkRepository).should(times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(FestivalTicketLink::getLabel, FestivalTicketLink::getUrl)
                .containsExactly(
                        tuple("인터파크", "https://tickets.example/a?x=1,2"),
                        tuple(null, "https://melon.example/b"));
    }

    @Test
    void http와_도메인_대소문자_끝_슬래시만_다른_URL도_같은_링크로_건너뛴다() {
        given(festivalRepository.findByIdForUpdate(7L)).willReturn(Optional.of(festival));
        given(ticketLinkRepository.findByFestivalId(7L)).willReturn(List.of(
                FestivalTicketLink.builder().festival(festival).url("https://Old.Example/goods/1").build()));

        BulkResult result = service.addLinks(7L, String.join("\n",
                "http://old.example/goods/1/",
                "https://old.example/Goods/1",
                "https://new.example/a/",
                "https://NEW.example/a"));

        assertThat(result.rows()).extracting(BulkResult.Row::status).containsExactly(
                Status.SKIPPED, Status.ADDED, Status.ADDED, Status.SKIPPED);
    }

    @Test
    void 큰따옴표로_감싼_이름과_URL을_읽는다() {
        TicketLinkBulkService.Draft draft = TicketLinkBulkService.parse("\"티켓, 공식\",\"https://a.example/x\"");

        assertThat(draft).isEqualTo(new TicketLinkBulkService.Draft("티켓, 공식", "https://a.example/x"));
    }

    @Test
    void 줄_끝_쉼표는_URL에서_떼고_앞에_특수_문자가_있어도_URL을_자르지_않는다() {
        assertThat(TicketLinkBulkService.parse("인터파크,https://t.example/goods/123,,"))
                .isEqualTo(new TicketLinkBulkService.Draft("인터파크", "https://t.example/goods/123"));
        assertThat(TicketLinkBulkService.parse("İstanbul Fest, HTTPS://a.example"))
                .isEqualTo(new TicketLinkBulkService.Draft("İstanbul Fest", "HTTPS://a.example"));
    }

    @Test
    void 주소_없이_앞부분만_있으면_그_줄만_실패한다() {
        assertThatThrownBy(() -> TicketLinkBulkService.parse("인터파크, https://"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void 너무_긴_URL과_공백이_든_URL은_그_줄만_실패한다() {
        assertThatThrownBy(() -> TicketLinkBulkService.parse("https://a.example/" + "x".repeat(500)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> TicketLinkBulkService.parse("https://a.example https://b.example"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void 휴지통에_있는_페스티벌에는_추가하지_않는다() {
        festival.softDelete();
        given(festivalRepository.findByIdForUpdate(7L)).willReturn(Optional.of(festival));

        assertThatThrownBy(() -> service.addLinks(7L, "https://a.example"))
                .isInstanceOf(InvalidRequestException.class);
    }
}
