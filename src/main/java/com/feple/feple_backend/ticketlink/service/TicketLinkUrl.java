package com.feple.feple_backend.ticketlink.service;

import java.util.Locale;

/**
 * 같은 예매 링크인지 가리는 값. 사람이 다르게 적기 쉬운 부분은 무시한다 — http/https, 도메인의 대소문자,
 * 끝의 "/". 경로·쿼리는 대소문자까지 그대로 비교한다(예매처마다 다른 상품을 가리킬 수 있다).
 */
final class TicketLinkUrl {

    private static final String SCHEME_END = "://";
    private static final String HOST_END = "/?#";

    private TicketLinkUrl() {}

    static String key(String url) {
        String text = url.strip();
        int schemeEnd = text.indexOf(SCHEME_END);
        String rest = schemeEnd < 0 ? text : text.substring(schemeEnd + SCHEME_END.length());
        int hostEnd = indexOfAny(rest, HOST_END);
        String host = hostEnd < 0 ? rest : rest.substring(0, hostEnd);
        String key = host.toLowerCase(Locale.ROOT) + (hostEnd < 0 ? "" : rest.substring(hostEnd));
        int end = key.length();
        while (end > 0 && key.charAt(end - 1) == '/') end--;
        return key.substring(0, end);
    }

    private static int indexOfAny(String text, String characters) {
        for (int i = 0; i < text.length(); i++) {
            if (characters.indexOf(text.charAt(i)) >= 0) return i;
        }
        return -1;
    }
}
