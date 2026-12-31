package com.feple.feple_backend.festival.service;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.entity.FestivalLike;
import com.feple.feple_backend.festival.repository.FestivalLikeRepository;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.global.EntityLoader;
import com.feple.feple_backend.global.LikeToggler;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FestivalLikeService {

    private final FestivalLikeRepository festivalLikeRepository;
    private final FestivalRepository festivalRepository;
    private final UserRepository userRepository;

    public boolean isLiked(Long festivalId, Long userId) {
        if (userId == null) return false;
        return festivalLikeRepository.existsByUserIdAndFestivalId(userId, festivalId);
    }

    @Transactional
    public boolean toggleLike(Long festivalId, Long userId) {
        // 추가 경로에서 매칭 없는 DELETE의 갭 락을 잡지 않도록 존재 조회로 분기한다 —
        // 같은 유저가 여러 페스티벌을 동시에 좋아요할 때(온보딩) 빈 인덱스 구간에
        // 겹쳐 잡히는 갭 락 데드락을 피하기 위함. festival/user 엔티티는 실제로
        // 저장이 필요한 추가 경로에서만 로드한다(취소 경로는 ID만 사용).
        return LikeToggler.toggleByExistence(
                () -> festivalLikeRepository.existsByUserIdAndFestivalId(userId, festivalId),
                () -> festivalLikeRepository.deleteByUserIdAndFestivalId(userId, festivalId),
                () -> festivalRepository.decrementLikeCount(festivalId),
                () -> {
                    // 휴지통에 있는 페스티벌은 새로 찜할 수 없다(취소 경로는 ID만 써서 그대로 허용)
                    Festival festival = EntityLoader.getOrThrow(
                            festivalRepository::findByIdAndDeletedAtIsNull, festivalId, "페스티벌");
                    User user = EntityLoader.getOrThrow(userRepository::findById, userId, "사용자");
                    festivalLikeRepository.saveAndFlush(FestivalLike.of(user, festival));
                    festivalRepository.incrementLikeCount(festivalId);
                });
    }

    /** 회원 탈퇴 시 해당 유저의 페스티벌 좋아요 데이터 일괄 제거 */
    @Transactional
    public void removeAllByUser(Long userId) {
        festivalLikeRepository.decrementFestivalLikeCountByUserId(userId);
        festivalLikeRepository.deleteByUserId(userId);
    }
}
