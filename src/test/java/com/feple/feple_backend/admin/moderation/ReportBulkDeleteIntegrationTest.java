package com.feple.feple_backend.admin.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;

import com.feple.feple_backend.admin.account.AdminPermission;
import com.feple.feple_backend.artist.entity.Artist;
import com.feple.feple_backend.artist.photo.entity.ArtistGalleryPhoto;
import com.feple.feple_backend.artist.photo.entity.ArtistGalleryPhotoReport;
import com.feple.feple_backend.artist.photo.repository.ArtistGalleryPhotoReportRepository;
import com.feple.feple_backend.artist.photo.repository.ArtistGalleryPhotoRepository;
import com.feple.feple_backend.artist.repository.ArtistRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.global.entity.ReportReason;
import com.feple.feple_backend.global.entity.ReportStatus;
import com.feple.feple_backend.notification.service.NotificationService;
import com.feple.feple_backend.post.entity.BoardType;
import com.feple.feple_backend.post.entity.Post;
import com.feple.feple_backend.post.entity.PostReport;
import com.feple.feple_backend.post.event.PostDeletedByAdminEvent;
import com.feple.feple_backend.post.repository.PostReportRepository;
import com.feple.feple_backend.post.repository.PostRepository;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.repository.UserRepository;
import com.feple.feple_backend.user.service.PointService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 신고 목록의 일괄 삭제를 실제 보안 체인·트랜잭션으로 검증한다. 같은 대상을 여러 사람이 신고하면 신고 목록에
 * 그 대상이 여러 줄로 나오고, 관리자는 그 줄들을 함께 골라 일괄 삭제한다.
 *
 * <p>예전에는 서비스의 기본 메서드가 자기 메서드를 불러 건마다 트랜잭션이 없었다 — 게시글은 신고가 대기로 남고
 * 작성자 알림·포인트 차감이 겹쳤으며, 사진은 트랜잭션이 필요한 삭제 쿼리가 실패했다.
 *
 * <p>트랜잭션 경계가 검증 대상이라 테스트 자체는 트랜잭션 밖에서 돌고, 만든 행은 끝나고 지운다.
 * 알림·포인트 리스너는 목으로 바꿔 비동기로 행을 만들지 않게 한다(이벤트 발행 수는 기록으로 센다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@RecordApplicationEvents
class ReportBulkDeleteIntegrationTest {

    private static final String ADMIN = "bulk-report-it-admin";

    @Autowired MockMvc mockMvc;
    @Autowired PostRepository postRepository;
    @Autowired PostReportRepository postReportRepository;
    @Autowired ArtistRepository artistRepository;
    @Autowired ArtistGalleryPhotoRepository photoRepository;
    @Autowired ArtistGalleryPhotoReportRepository photoReportRepository;
    @Autowired UserRepository userRepository;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired ApplicationEvents events;
    @PersistenceContext EntityManager em;

    @MockitoBean FileStorageService fileStorageService;
    @MockitoBean NotificationService notificationService;
    @MockitoBean PointService pointService;

    private final List<Long> userIds = new ArrayList<>();
    private Long postId;
    private Long photoId;
    private Long artistId;

    @AfterEach
    void tearDown() {
        transactionTemplate.executeWithoutResult(status -> {
            if (postId != null) {
                deleteById("DELETE FROM post_report WHERE post_id = :id", postId);
                deleteById("DELETE FROM post WHERE id = :id", postId);
            }
            if (photoId != null) {
                deleteById("DELETE FROM artist_photo_report WHERE photo_id = :id", photoId);
                deleteById("DELETE FROM artist_photos WHERE id = :id", photoId);
            }
            if (artistId != null) deleteById("DELETE FROM artist WHERE id = :id", artistId);
            em.createNativeQuery("DELETE FROM admin_logs WHERE admin_username = :name")
                    .setParameter("name", ADMIN).executeUpdate();
            if (!userIds.isEmpty()) {
                em.createNativeQuery("DELETE FROM users WHERE id IN (:ids)").setParameter("ids", userIds).executeUpdate();
            }
        });
    }

    @Test
    void 같은_글의_신고_여러_건을_일괄_삭제하면_글은_한_번만_지우고_신고는_모두_처리된다() throws Exception {
        List<Long> reportIds = Objects.requireNonNull(transactionTemplate.execute(status -> {
            User author = saveUser("bulk-post-author");
            Post post = postRepository.save(Post.builder().title("신고된 글").content("내용").user(author)
                    .boardType(BoardType.FREE).build());
            postId = post.getId();
            return List.of(
                    postReportRepository.save(PostReport.builder().post(post).reporter(saveUser("bulk-post-r1"))
                            .reason(ReportReason.ABUSE).build()).getId(),
                    postReportRepository.save(PostReport.builder().post(post).reporter(saveUser("bulk-post-r2"))
                            .reason(ReportReason.SPAM).build()).getId());
        }));

        mockMvc.perform(bulkDelete("post", reportIds))
                .andExpect(flash().attribute("successMessage", "2건의 콘텐츠를 삭제하고 신고를 처리했습니다."));

        assertThat(postReportRepository.findAllById(reportIds)).extracting(PostReport::getStatus)
                .containsOnly(ReportStatus.POST_DELETED);
        // 작성자 알림·포인트 차감은 이 이벤트 한 번에서 나온다
        assertThat(events.stream(PostDeletedByAdminEvent.class)).hasSize(1);
    }

    @Test
    void 같은_사진의_신고_여러_건을_일괄_삭제하면_사진과_신고가_지워진다() throws Exception {
        List<Long> reportIds = Objects.requireNonNull(transactionTemplate.execute(status -> {
            Artist artist = artistRepository.save(Artist.builder().name("일괄 삭제 아티스트").build());
            artistId = artist.getId();
            ArtistGalleryPhoto photo = photoRepository.save(new ArtistGalleryPhoto(artist, saveUser("bulk-photo-uploader"),
                    "artists/photos/bulk.jpg", "image/jpeg", "사진", null, false));
            photoId = photo.getId();
            return List.of(
                    photoReportRepository.save(ArtistGalleryPhotoReport.builder().photo(photo)
                            .reporter(saveUser("bulk-photo-r1")).reason(ReportReason.OBSCENE).build()).getId(),
                    photoReportRepository.save(ArtistGalleryPhotoReport.builder().photo(photo)
                            .reporter(saveUser("bulk-photo-r2")).reason(ReportReason.SPAM).build()).getId());
        }));

        mockMvc.perform(bulkDelete("photo", reportIds))
                .andExpect(flash().attribute("successMessage", "2건의 콘텐츠를 삭제하고 신고를 처리했습니다."));

        assertThat(photoRepository.findById(photoId)).isEmpty();
        assertThat(photoReportRepository.findAllById(reportIds)).isEmpty();
    }

    private User saveUser(String oauthId) {
        User saved = userRepository.save(User.builder().oauthId(oauthId).nickname(oauthId).build());
        userIds.add(saved.getId());
        return saved;
    }

    private void deleteById(String sql, Long id) {
        em.createNativeQuery(sql).setParameter("id", id).executeUpdate();
    }

    private static MockHttpServletRequestBuilder bulkDelete(String type, List<Long> ids) {
        return post("/admin/reports/bulk-delete")
                .with(csrf())
                .with(user(ADMIN).authorities(
                        new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority(
                                AdminPermission.REPORTS.readAuthority()),
                        new SimpleGrantedAuthority(
                                AdminPermission.REPORTS.writeAuthority())))
                .param("type", type).param("status", "PENDING")
                .param("ids", ids.stream().map(String::valueOf).toArray(String[]::new));
    }
}
