package com.feple.feple_backend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.feple.feple_backend.admin.auth.AdminLoginFailureHandler;
import com.feple.feple_backend.admin.auth.AdminLoginLockoutFilter;
import com.feple.feple_backend.admin.auth.AdminLoginSuccessHandler;
import com.feple.feple_backend.admin.auth.AdminLogoutSuccessHandler;
import com.feple.feple_backend.admin.auth.AdminSessionEndHandler;
import com.feple.feple_backend.auth.jwt.JwtAuthenticationFilter;
import com.feple.feple_backend.auth.jwt.JwtProvider;
import com.feple.feple_backend.file.CdnProperties;
import com.feple.feple_backend.file.S3Properties;
import com.feple.feple_backend.global.exception.ErrorCode;
import com.feple.feple_backend.global.exception.ErrorResponse;
import com.feple.feple_backend.user.repository.UserRepository;
import com.feple.feple_backend.user.service.UserAccessTrackingService;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
public class SecurityConfig {

    /** 호스트가 통째로 와일드카드인 출처 — "*", "https://*", "http://*:8080" 등. */
    private static final Pattern ANY_HOST_ORIGIN =
            Pattern.compile("^(?:\\*|[A-Za-z][A-Za-z0-9+.\\-]*://\\*(?::\\d+)?)$");

    /** springdoc이 서빙하는 API 문서 경로. */
    private static final String[] API_DOC_PATHS = {"/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**"};

    private final JwtProvider jwtProvider;
    private final AdminLoginFailureHandler adminLoginFailureHandler;
    private final AdminLoginSuccessHandler adminLoginSuccessHandler;
    private final AdminLogoutSuccessHandler adminLogoutSuccessHandler;
    private final AdminSessionEndHandler adminSessionEndHandler;
    // JPA 리포지토리/JPA 의존 서비스를 이 @Configuration 생성자에서 즉시(eager) 주입하면,
    // EnableJpaRepositories가 jpaSharedEM_entityManagerFactory 등록을 마치기 전에
    // (SecurityFilterChain·필터 빈 처리 중) 먼저 해석돼 "Cannot resolve reference to bean
    // 'jpaSharedEM_entityManagerFactory'"로 기동이 실패할 수 있다 (2026-07-29, 08-01 세 차례 관측).
    // 생성자 파라미터의 @Lazy 프록시로 실제 해석을 첫 요청 시점까지 미룬다 — 필드에 @Lazy를 달면
    // @RequiredArgsConstructor가 생성자 파라미터로 복사하지 않아 무효였다.
    private final UserRepository userRepository;
    private final UserAccessTrackingService userAccessTrackingService;
    private final ObjectMapper objectMapper;
    private final S3Properties s3Properties;
    private final CdnProperties cdnProperties;

    public SecurityConfig(JwtProvider jwtProvider,
                          AdminLoginFailureHandler adminLoginFailureHandler,
                          AdminLoginSuccessHandler adminLoginSuccessHandler,
                          AdminLogoutSuccessHandler adminLogoutSuccessHandler,
                          AdminSessionEndHandler adminSessionEndHandler,
                          @Lazy UserRepository userRepository,
                          @Lazy UserAccessTrackingService userAccessTrackingService,
                          ObjectMapper objectMapper,
                          S3Properties s3Properties,
                          CdnProperties cdnProperties) {
        this.jwtProvider = jwtProvider;
        this.adminLoginFailureHandler = adminLoginFailureHandler;
        this.adminLoginSuccessHandler = adminLoginSuccessHandler;
        this.adminLogoutSuccessHandler = adminLogoutSuccessHandler;
        this.adminSessionEndHandler = adminSessionEndHandler;
        this.userRepository = userRepository;
        this.userAccessTrackingService = userAccessTrackingService;
        this.objectMapper = objectMapper;
        this.s3Properties = s3Properties;
        this.cdnProperties = cdnProperties;
    }

    @Value("${app.cors.allowed-origins:http://localhost:8080}")
    private String allowedOrigins;

    // ── 0. Swagger UI 전용 FilterChain ──
    // 이 체인은 인증 없이(permitAll, JWT 필터 없음) API 문서를 열어주므로, "문서를 공개해도 되는
    // 환경"이라고 명시적으로 선언했을 때만 등록한다. 프로퍼티가 없으면 빈 자체가 만들어지지 않아
    // /v3/api-docs·/swagger-ui는 catch-all인 apiFilterChain(@Order(3), anyRequest().authenticated())
    // 으로 떨어져 401이 된다 — fail-closed.
    //
    // springdoc.api-docs.enabled를 게이트로 쓰지 않는 이유: 배포 시크릿(APPLICATION_LOCAL_YAML)에
    // 개발자의 로컬 설정이 통째로 복사돼 들어가면 그 안의 springdoc.*.enabled=true가 문서 생성과
    // 공개 접근을 한꺼번에 켜버린다(2026-09-23 운영에서 /v3/api-docs가 200으로 열려 있던 원인 —
    // 엔드포인트 121개·DTO 80개 노출). 게이트를 별도 키로 분리하면 시크릿에 springdoc 설정이
    // 남아 있어도 문서는 인증을 요구한다.
    //
    // 참고: application-local.yaml은 프로필이 아니라 spring.config.import로 로드되므로
    // @Profile("local")은 이 프로젝트에서 동작하지 않는다(활성 프로필이 없음).
    @Bean
    @Order(1)
    @ConditionalOnProperty(name = "app.swagger.public-access", havingValue = "true")
    public SecurityFilterChain swaggerFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher(API_DOC_PATHS)
            .headers(headers -> headers
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; " +
                    "script-src 'self' 'unsafe-inline'; " +
                    "style-src 'self' 'unsafe-inline'; " +
                    "img-src 'self' data:; " +
                    "connect-src 'self'"))
                .frameOptions(frame -> frame.sameOrigin()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());

        return http.build();
    }

    // ── 1. 관리자 페이지용 FilterChain (세션 기반 폼 로그인, CSRF 활성화) ──
    @Bean
    @Order(2)
    public SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
        http
            // actuator/prometheus, metrics는 관리자 세션 인증을 그대로 재사용한다 — apiFilterChain은
            // 앱 유저(JWT, users.role) 기준이라 실제로 UserRole.ADMIN을 가진 계정이 시드/운영되지 않아
            // hasRole("ADMIN")을 걸어도 아무도 접근할 수 없었다(2026-09-10 자체 리뷰에서 발견).
            .securityMatcher("/admin/**", "/css/**", "/js/**", "/img/**",
                "/actuator/prometheus", "/actuator/metrics/**")
            .headers(headers -> headers
                .contentSecurityPolicy(csp -> csp.policyDirectives(buildAdminCsp()))
                .frameOptions(frame -> frame.deny()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**", "/js/**", "/img/**").permitAll()
                // formLogin().permitAll()은 로그인 화면 주소를 쿼리까지 정확히 비교해, ?timeout=true 같은
                // 만료 안내 주소가 로그인 필요로 막혀 안내 없는 로그인 화면으로 다시 넘어갔다. 경로만 보고 허용한다.
                .requestMatchers(HttpMethod.GET, "/admin/login").permitAll()
                .anyRequest().hasRole("ADMIN"))
            // 실패 횟수 제한으로 잠긴 IP·아이디는 비밀번호 검사 전에 돌려보낸다 (CSRF 검사 뒤에 돈다)
            .addFilterBefore(new AdminLoginLockoutFilter(adminLoginFailureHandler),
                UsernamePasswordAuthenticationFilter.class)
            .formLogin(form -> form
                .loginPage("/admin/login")
                .loginProcessingUrl("/admin/login")
                .successHandler(adminLoginSuccessHandler)
                .failureHandler(adminLoginFailureHandler)
                .permitAll())
            .logout(logout -> logout
                .logoutUrl("/admin/logout")
                .logoutSuccessHandler(adminLogoutSuccessHandler)
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .permitAll())
            .sessionManagement(sm -> sm
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                .sessionFixation().changeSessionId()
                .maximumSessions(1)
                .sessionRegistry(adminSessionRegistry())
                .expiredSessionStrategy(adminSessionEndHandler))
            // 세션이 끝난 뒤의 요청이 로그인 화면으로 조용히 넘어가 성공처럼 보이지 않도록 이유를 알린다.
            // invalidSessionStrategy는 만료된 세션으로 온 저장 요청의 CSRF 토큰 누락 처리에도 쓰인다.
            .sessionManagement(sm -> sm.invalidSessionStrategy(adminSessionEndHandler))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(adminSessionEndHandler)
                .accessDeniedPage("/admin/access-denied"));

        return http.build();
    }

    // 계정 비활성화/삭제/역할변경 시 해당 관리자의 기존 세션을 즉시 만료시키기 위해 빈으로 노출한다
    // (AdminAccountService에서 주입받아 사용). HttpSessionEventPublisher 없이는 세션 소멸이
    // 레지스트리에 반영되지 않아 만료된 세션이 유령 엔트리로 남는다.
    @Bean
    public SessionRegistry adminSessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    // ── 2. API용 FilterChain (JWT Stateless) ──
    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter() {
        return new JwtAuthenticationFilter(jwtProvider, userRepository, userAccessTrackingService);
    }

    // Spring Boot가 Filter Bean을 서블릿 체인에 자동 등록하지 않도록 비활성화
    // — Spring Security 필터 체인에서만 동작해야 이중 실행을 방지할 수 있음
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> reg = new FilterRegistrationBean<>(filter);
        reg.setEnabled(false);
        return reg;
    }

    @Bean
    @Order(3)
    public SecurityFilterChain apiFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter) throws Exception {
        http
            .headers(headers -> headers
                .contentTypeOptions(ct -> {})          // X-Content-Type-Options: nosniff
                .frameOptions(frame -> frame.deny())   // X-Frame-Options: DENY
                .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'")))
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // API 문서는 swaggerFilterChain(공개 선언 시)에서만 연다. 여기로 떨어졌다는 건 공개를
                // 선언하지 않은 환경이다 — 아래 anyRequest().authenticated()에 맡기면 가입만 하면
                // 받는 앱 토큰으로 문서 전체가 열리므로(운영 설정에 springdoc이 켜져 있을 때) 항상 거부한다.
                .requestMatchers(API_DOC_PATHS).denyAll()
                .requestMatchers("/auth/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                // 앱 콜드스타트 시 강제 업데이트·점검 여부를 판단하는 설정 조회 — 로그인 전에 호출된다
                .requestMatchers(HttpMethod.GET, "/app/config").permitAll()
                .requestMatchers(HttpMethod.GET, "/users/check-nickname").permitAll()
                .requestMatchers("/favicon.ico", "/error").permitAll()
                // /posts/my/** 전체, 임시저장 조회, 스크랩 목록 조회는 인증 필수
                // (아래 /posts/** permitAll보다 먼저 와야 함 — 순서 바뀌면 다시 공개됨)
                .requestMatchers(HttpMethod.GET, "/posts/my/**", "/posts/draft", "/posts/scrapped").authenticated()
                // "내 노래 요청 목록"은 계정 전용인데 아래 /artists/** 와일드카드에 딸려 공개돼 있었다.
                // 비로그인으로 호출하면 userId=null이 그대로 리포지토리까지 내려가 401이 아닌 400이 났다.
                // (아래 permitAll보다 먼저 와야 함 — 순서가 바뀌면 다시 공개된다)
                .requestMatchers(HttpMethod.GET, "/artists/*/song-requests").authenticated()
                .requestMatchers(HttpMethod.GET, "/festivals/**", "/artists/**",
                    "/posts/**", "/comments/**", "/notices/**").permitAll()
                // 비로그인 게스트도 접근하는 비계정 콘텐츠 (Apple 가이드라인 5.1.1(v)):
                // 통합 검색, 페스티벌 별점 요약·리뷰, 내 인증 상태(비로그인이면 NONE 반환).
                // 프론트의 게스트 둘러보기 화면들이 이 엔드포인트를 호출하므로 permitAll
                // 목록에서 빠지면 401 → 프론트 강제 로그아웃 정리로 이어진다.
                // 와일드카드가 아닌 정확한 경로만 나열한다 — SearchController에 향후
                // 개인화 서브경로(검색 기록 등)가 추가돼도 자동으로 공개되지 않도록.
                // (검색어 로그 저장은 SearchService가 비로그인 요청에 대해 건너뛴다.
                //  조회수 증가 POST /posts/*/view는 write라 계속 인증 필수 —
                //  게스트 화면에서는 호출 자체를 생략한다.)
                .requestMatchers(HttpMethod.GET, "/search", "/search/suggestions").permitAll()
                .requestMatchers(HttpMethod.GET,
                    "/certifications/festival/*/rating",
                    "/certifications/festival/*/reviews",
                    "/certifications/cert-state").permitAll()
                .anyRequest().authenticated())
            .httpBasic(hb -> hb.disable())
            .formLogin(fl -> fl.disable())
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, e) -> {
                    // JwtAuthenticationFilter가 만료/변조/정지 등 구체적인 실패 사유를 request attribute로
                    // 남겨뒀다면(보호된 엔드포인트라 인증이 필요해진 경우) 그 사유를 그대로 응답한다.
                    // 토큰 자체가 없었던 경우(비로그인)는 일반적인 로그인 필요 메시지를 사용한다.
                    Object failureAttr = req.getAttribute(JwtAuthenticationFilter.JWT_FAILURE_ATTRIBUTE);
                    HttpStatus status = HttpStatus.UNAUTHORIZED;
                    String message = "로그인이 필요합니다.";
                    ErrorCode code = ErrorCode.UNAUTHORIZED;
                    if (failureAttr instanceof JwtAuthenticationFilter.JwtFailure failure) {
                        status = failure.status();
                        message = failure.message();
                        code = failure.code();
                    }
                    ErrorResponse body = ErrorResponse.of(status, message, code);
                    res.setStatus(status.value());
                    res.setContentType(MediaType.APPLICATION_JSON_VALUE + ";charset=UTF-8");
                    res.getWriter().write(objectMapper.writeValueAsString(body));
                }))
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        // 빈 항목을 먼저 걸러낸다 — "".split(",")는 [""]를 돌려주므로, 설정이 비어 있어도
        // 이전에는 origins가 비지 않아 아래 가드를 통과하고 "아무 출처도 매칭되지 않는"
        // 패턴으로 조용히 부팅됐다(모든 브라우저 클라이언트가 CORS 차단).
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(o -> !o.isBlank())
                .toList();
        if (origins.isEmpty()) {
            throw new IllegalStateException(
                    "CORS 허용 출처가 없습니다. CORS_ALLOWED_ORIGINS 환경변수를 확인하세요.");
        }
        // setAllowedOriginPatterns는 '*'를 와일드카드로 해석하므로 "*" 문자열만 막는 것으로는
        // 부족하다 — "https://*"처럼 호스트가 통째로 와일드카드면 모든 출처가 허용된다.
        // "https://*.feple.com" 같은 서브도메인 패턴은 그대로 허용한다.
        List<String> anyHostPatterns = origins.stream()
                .filter(o -> ANY_HOST_ORIGIN.matcher(o).matches())
                .toList();
        if (!anyHostPatterns.isEmpty()) {
            throw new IllegalStateException(
                    "모든 출처를 허용하는 CORS 패턴은 사용할 수 없습니다: " + anyHostPatterns
                            + " — CORS_ALLOWED_ORIGINS에 구체적인 출처를 지정하세요.");
        }
        config.setAllowedOriginPatterns(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With", "Accept"));
        config.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private String buildAdminCsp() {
        String s3Bucket = s3Properties.bucket();
        String cdnBaseUrl = cdnProperties.baseUrl();
        String s3Origin = (s3Bucket == null || s3Bucket.isBlank())
                ? "https://*.s3.ap-northeast-2.amazonaws.com"
                : "https://" + s3Bucket + ".s3.ap-northeast-2.amazonaws.com";
        String cdnOrigin = (cdnBaseUrl == null || cdnBaseUrl.isBlank()) ? "" : " " + cdnBaseUrl;
        return "default-src 'self'; " +
               // 카카오맵 SDK는 본체 스크립트를 t1.kakaocdn.net, 지도 타일을 mts.kakaocdn.net에서 페이지 프로토콜에 맞춰 받는다
               "script-src 'self' 'unsafe-inline' https://dapi.kakao.com https://t1.kakaocdn.net http://t1.kakaocdn.net https://t1.daumcdn.net http://t1.daumcdn.net https://s1.daumcdn.net http://s1.daumcdn.net https://maps.googleapis.com https://maps.gstatic.com https://cdn.jsdelivr.net; " +
               "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; " +
               "font-src 'self' data: https://fonts.gstatic.com; " +
               "img-src 'self' data: " + s3Origin + cdnOrigin + " http://t1.daumcdn.net https://t1.daumcdn.net http://s1.daumcdn.net https://s1.daumcdn.net http://mts.daumcdn.net https://mts.daumcdn.net http://mts.kakaocdn.net https://mts.kakaocdn.net http://img1.kakaocdn.net http://t1.kakaocdn.net https://t1.kakaocdn.net http://k.kakaocdn.net https://i.ytimg.com https://maps.gstatic.com https://maps.googleapis.com; " +
               "connect-src 'self' https://maps.googleapis.com https://maps.gstatic.com https://dapi.kakao.com http://dapi.kakao.com https://apis.map.kakao.com http://apis.map.kakao.com https://cdn.jsdelivr.net; " +
               // base-uri: <base> 태그 인젝션으로 상대 경로를 외부로 납치하는 공격 차단
               "base-uri 'self'; " +
               // form-action: 폼 제출 대상을 동일 출처로 한정 (피싱 사이트로의 데이터 탈취 방지)
               "form-action 'self'; " +
               // frame-ancestors: X-Frame-Options: DENY와 이중으로 클릭재킹 차단
               "frame-ancestors 'none';";
    }
}
