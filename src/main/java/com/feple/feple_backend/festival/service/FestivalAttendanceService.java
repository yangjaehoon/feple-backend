package com.feple.feple_backend.festival.service;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.entity.FestivalAttendance;
import com.feple.feple_backend.festival.repository.FestivalAttendanceRepository;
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
public class FestivalAttendanceService {

    private final FestivalAttendanceRepository attendanceRepository;
    private final FestivalRepository festivalRepository;
    private final UserRepository userRepository;

    public boolean isAttending(Long festivalId, Long userId) {
        return attendanceRepository.existsByUserIdAndFestivalId(userId, festivalId);
    }

    @Transactional
    public boolean toggleAttending(Long festivalId, Long userId) {
        // 페스티벌·사용자는 저장이 필요한 추가 경로에서만 읽는다. 추가는 휴지통에 있는 페스티벌을 거부하고
        // (앱에 캐시된 상세 화면에서 누르면 지운 페스티벌의 참석 수가 오르던 문제), 취소는 그대로 허용한다.
        return LikeToggler.toggle(
                () -> attendanceRepository.deleteByUserIdAndFestivalId(userId, festivalId),
                () -> festivalRepository.decrementAttendingCount(festivalId),
                () -> {
                    Festival festival = EntityLoader.getOrThrow(
                            festivalRepository::findByIdAndDeletedAtIsNull, festivalId, "페스티벌");
                    User user = EntityLoader.getOrThrow(userRepository::findById, userId, "사용자");
                    attendanceRepository.saveAndFlush(FestivalAttendance.of(user, festival));
                    festivalRepository.incrementAttendingCount(festivalId);
                });
    }

    /** 회원 탈퇴 시 해당 유저의 페스티벌 참석 데이터 일괄 제거 */
    @Transactional
    public void removeAllByUser(Long userId) {
        attendanceRepository.decrementAttendingCountByUserId(userId);
        attendanceRepository.deleteByUserId(userId);
    }
}
