package com.feple.feple_backend.artist.event;

/**
 * 관리자가 아티스트를 삭제(휴지통으로 이동)할 때 삭제와 같은 트랜잭션 안에서 발행된다. 아티스트를 참조하는
 * 다른 도메인이 artist → 그 도메인 의존 없이 함께 정리할 수 있게 한다(예: 그 아티스트로 등록된 후보 아티스트).
 */
public record ArtistDeletedEvent(Long artistId) {}
