package com.feple.feple_backend.search.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.feple.feple_backend.festival.entity.Festival;
import com.feple.feple_backend.festival.repository.FestivalRepository;
import com.feple.feple_backend.file.service.FileStorageService;
import com.feple.feple_backend.post.entity.BoardType;
import com.feple.feple_backend.post.entity.Post;
import com.feple.feple_backend.post.repository.PostRepository;
import com.feple.feple_backend.user.entity.User;
import com.feple.feple_backend.user.repository.UserRepository;
import io.awspring.cloud.s3.S3Template;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// 제목 검색이 실제 MySQL(운영 콜레이션)에서 검색어가 그대로 든 제목만 찾는지 확인한다.
// 예전 FULLTEXT(ngram) 검색은 불용어 "i"가 든 조각을 버려 "zico"로 "co"가 든 제목까지 찾고,
// "radio"로는 "Radiohead"를 못 찾았다.
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class TitleSearchIntegrationTest {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @DynamicPropertySource
    static void overrideSchemaManagement(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.MySQLDialect");
    }

    @Autowired PostRepository postRepository;
    @Autowired FestivalRepository festivalRepository;
    @Autowired UserRepository userRepository;
    @PersistenceContext EntityManager em;
    @Autowired PlatformTransactionManager txManager;

    @MockitoBean FileStorageService fileStorageService;
    @MockitoBean S3Template s3Template;

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10);

    private User user;
    private final List<Post> posts = new ArrayList<>();
    private final List<Festival> festivals = new ArrayList<>();

    @BeforeEach
    void setUp() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        user = userRepository.save(User.builder()
                .oauthId("title-search-user-" + unique).nickname("제목검색" + unique).build());

        for (String title : List.of("ZICO 콘서트", "Coldplay Concert", "Radiohead Live", "여름밤페스티벌")) {
            posts.add(postRepository.save(Post.builder()
                    .title(title).content("내용").user(user).boardType(BoardType.FREE)
                    .createdAt(LocalDateTime.now()).updatedAt(LocalDateTime.now())
                    .build()));
            festivals.add(festivalRepository.save(Festival.builder().title(title).build()));
        }
    }

    @AfterEach
    void tearDown() {
        // Post는 @SQLDelete로 deleteById()가 soft-delete(UPDATE deleted_at)만 수행해
        // users FK가 그대로 남는다 — native 쿼리로 물리 삭제한다(트랜잭션 필요).
        new TransactionTemplate(txManager).executeWithoutResult(status -> posts.forEach(post ->
                em.createNativeQuery("DELETE FROM post WHERE id = ?1").setParameter(1, post.getId()).executeUpdate()));
        festivals.forEach(festival -> festivalRepository.deleteById(festival.getId()));
        if (user != null) userRepository.deleteById(user.getId());
    }

    @ParameterizedTest
    @CsvSource({"zico, ZICO 콘서트", "radio, Radiohead Live", "페스티벌, 여름밤페스티벌"})
    void 검색어가_그대로_든_제목만_찾는다(String keyword, String expectedTitle) {
        assertThat(festivalRepository.findByTitleKeywordPaged(keyword, FIRST_PAGE))
                .extracting(Festival::getTitle).containsExactly(expectedTitle);
        assertThat(postRepository.findByTitleContainingIgnoreCaseOrderByCreatedAtDesc(keyword, FIRST_PAGE))
                .extracting(Post::getTitle).containsExactly(expectedTitle);
        assertThat(postRepository.findByBoardTypeAndTitleContainingIgnoreCaseOrderByCreatedAtDesc(
                        BoardType.FREE, keyword, FIRST_PAGE))
                .extracting(Post::getTitle).containsExactly(expectedTitle);
    }
}
