package com.feple.feple_backend.global.exception;

import java.io.IOException;
import java.util.NoSuchElementException;
import org.apache.catalina.connector.ClientAbortException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.reactive.function.client.WebClientException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 의도적으로 작성한 "찾을 수 없음" 메시지 — 그대로 노출한다.
    // (ResourceNotFoundException은 NoSuchElementException의 하위 타입이라 Spring이 이 핸들러를 먼저 선택한다)
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
        log.info("Resource not found: {}", ex.getMessage());
        return body(HttpStatus.NOT_FOUND, ex.getMessage(), ErrorCode.RESOURCE_NOT_FOUND);
    }

    // 순수 NoSuchElementException(JDK의 Optional.get()·Iterator.next() 등) — 메시지에 "No value present" 같은
    // 내부 구현이 노출될 수 있어 일반 메시지로 응답한다. 사용자용 "찾을 수 없음"은 ResourceNotFoundException.
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ErrorResponse> handleNoSuchElement(NoSuchElementException ex) {
        log.warn("Unexpected NoSuchElementException (앱 코드는 ResourceNotFoundException을 던져야 함): {}", ex.getMessage());
        return body(HttpStatus.NOT_FOUND, "리소스를 찾을 수 없습니다.", ErrorCode.RESOURCE_NOT_FOUND);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        FieldError first = ex.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = (first != null) ? first.getDefaultMessage() : "입력값이 올바르지 않습니다.";
        String field = (first != null) ? first.getField() : null;
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.withField(HttpStatus.BAD_REQUEST, message, ErrorCode.VALIDATION_FAILED, field));
    }

    // @RequestParam/@PathVariable에 붙은 @Min/@Max/@Size/@NotBlank 등 제약 위반 시 발생
    // (핸들러를 등록하지 않으면 catch-all Exception 핸들러로 떨어져 500이 반환됨)
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        log.debug("Parameter validation failed: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.", ErrorCode.VALIDATION_FAILED);
    }

    // 파라미터 타입 불일치 (예: Long 파라미터에 숫자가 아닌 값 전달)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.debug("Parameter type mismatch: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "요청 파라미터 형식이 올바르지 않습니다.", ErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        log.debug("Missing required parameter: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "필수 파라미터가 누락되었습니다.", ErrorCode.INVALID_REQUEST);
    }

    // 헤더·쿠키·경로변수 바인딩 실패 전반(MissingRequestHeaderException 등). 이 클래스에 catch-all
    // @ExceptionHandler(Exception)가 있어 ExceptionHandlerExceptionResolver가 항상 먼저 이기므로,
    // Spring이 기본으로 4xx에 매핑하는 예외도 전용 핸들러가 없으면 500 + log.error(Sentry)로 떨어진다.
    // 예: Authorization 헤더 없이 POST /auth/kakao 호출 → 400이어야 할 요청이 500으로 집계됐다.
    // (MissingServletRequestParameterException은 이 타입의 하위라 위 핸들러가 더 구체적이라 우선한다)
    @ExceptionHandler(ServletRequestBindingException.class)
    public ResponseEntity<ErrorResponse> handleRequestBinding(ServletRequestBindingException ex) {
        log.debug("Request binding failed: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않습니다.", ErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        log.debug("Unsupported media type: {}", ex.getContentType());
        return body(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다.", ErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        log.debug("Not acceptable media type requested: {}", ex.getMessage());
        return body(HttpStatus.NOT_ACCEPTABLE, "지원하지 않는 응답 형식입니다.", ErrorCode.INVALID_REQUEST);
    }

    // BadWordException extends IllegalArgumentException — Spring이 계층 깊이로 구체적인 핸들러를 먼저 선택
    @ExceptionHandler(BadWordException.class)
    public ResponseEntity<ErrorResponse> handleBadWord(BadWordException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.withField(HttpStatus.BAD_REQUEST, ex.getMessage(), ErrorCode.BAD_WORD, ex.getField()));
    }

    // 의도적으로 작성한 검증 메시지 — 그대로 노출한다. (InvalidRequestException은
    // IllegalArgumentException의 하위 타입이라 Spring이 이 핸들러를 먼저 선택한다)
    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequest(InvalidRequestException ex) {
        log.debug("Invalid request: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, ex.getMessage(), ErrorCode.ILLEGAL_ARGUMENT);
    }

    // 순수 IllegalArgumentException(JDK·라이브러리 발) — 메시지에 enum 상수명·클래스 경로 등
    // 내부 구현이 노출될 수 있어 일반 메시지로 응답한다. 사용자용 검증 메시지는 InvalidRequestException.
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        log.debug("Bad request: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "요청이 올바르지 않습니다.", ErrorCode.ILLEGAL_ARGUMENT);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        return body(HttpStatus.FORBIDDEN, "접근 권한이 없습니다.", ErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler(AuthenticationRequiredException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationRequired(AuthenticationRequiredException ex) {
        log.info("Authentication required: {}", ex.getMessage());
        return body(HttpStatus.UNAUTHORIZED, ex.getMessage(), ErrorCode.UNAUTHORIZED);
    }

    // 나이 확인에서 만 14세 미만으로 판정된 경우 — 계정은 이미 파기됐고, 클라이언트는 이 코드로
    // 안내 화면을 띄운다. 의도적으로 작성한 메시지라 그대로 노출한다.
    @ExceptionHandler(AgeRestrictedException.class)
    public ResponseEntity<ErrorResponse> handleAgeRestricted(AgeRestrictedException ex) {
        log.info("Age restricted: {}", ex.getMessage());
        return body(HttpStatus.FORBIDDEN, ex.getMessage(), ErrorCode.AGE_RESTRICTED);
    }

    // 정지 계정의 로그인·토큰 갱신 — JwtAuthenticationFilter의 정지 응답과 같은 코드로 내려
    // 클라이언트가 한 가지 판정(code == USER_BANNED)으로 안내한다.
    @ExceptionHandler(UserBannedException.class)
    public ResponseEntity<ErrorResponse> handleUserBanned(UserBannedException ex) {
        log.info("Banned user rejected: {}", ex.getMessage());
        return body(HttpStatus.FORBIDDEN, ex.getMessage(), ErrorCode.USER_BANNED);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyRequests(TooManyRequestsException ex) {
        log.warn("Rate limit exceeded: {}", ex.getMessage());
        return body(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), ErrorCode.RATE_LIMITED);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage(), ErrorCode.CONFLICT);
    }

    // unique/PK 중복만 여기로 (Spring이 MySQL 1062 등을 이 타입으로 변환). 좋아요/팔로우 등
    // check-then-act 토글의 동시 요청 경합도 포함 — 정상 트래픽이라 warn.
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateKey(DuplicateKeyException ex) {
        log.warn("Duplicate key (동시 요청 경합 또는 서비스 레이어 ConflictException 변환 누락 가능): {}",
                ex.getMostSpecificCause().getClass().getSimpleName());
        return body(HttpStatus.CONFLICT, "이미 존재하는 데이터입니다.", ErrorCode.CONFLICT);
    }

    // NOT NULL·FK·길이 초과 등 unique 외의 무결성 위반 — 대부분 서버 측 결함이므로 500으로 노출해
    // 409로 위장돼 모니터링에서 묻히지 않게 한다.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.error("Data integrity violation: {}", ex.getMostSpecificCause().getClass().getSimpleName(), ex.getMostSpecificCause());
        return body(HttpStatus.INTERNAL_SERVER_ERROR,
                "데이터 처리 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", ErrorCode.SERVER_ERROR);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableMessage(HttpMessageNotReadableException ex) {
        log.debug("Malformed request body: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않습니다.", ErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return body(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다.", ErrorCode.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return body(HttpStatus.PAYLOAD_TOO_LARGE, "파일 크기가 허용 범위를 초과했습니다.", ErrorCode.FILE_TOO_LARGE);
    }

    // 업로드 요청에 파일 파트가 빠졌거나(MissingServletRequestPartException) 멀티파트 형식이 아닌 경우
    // (MultipartException) — 둘 다 ServletRequestBindingException 계열이 아니라 전용 핸들러가 없으면
    // catch-all로 떨어져 500 + log.error가 된다. 클라이언트 요청 문제이므로 400.
    // (MaxUploadSizeExceededException은 MultipartException의 하위라 위 핸들러가 더 구체적이라 우선한다)
    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<ErrorResponse> handleMalformedMultipart(Exception ex) {
        log.debug("Malformed multipart request: {}", ex.getMessage());
        return body(HttpStatus.BAD_REQUEST, "업로드할 파일이 없거나 요청 형식이 올바르지 않습니다.", ErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException ex) {
        log.error("Illegal state: {}", ex.getMessage(), ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", ErrorCode.ILLEGAL_STATE);
    }

    // 사용자가 응답(주로 이미지 등 리소스 스트리밍) 수신 도중 연결을 끊은 흔한 상황 — 서버 오류가
    // 아니므로 ERROR로 남기지 않고, 이미 끊긴 연결에 응답을 쓰려는 시도도 하지 않는다(시도해도 다시
    // 실패해 ExceptionHandlerExceptionResolver가 WARN을 추가로 남길 뿐이다). IOException보다 구체적인
    // 타입이라 Spring이 이 핸들러를 먼저 선택한다.
    @ExceptionHandler(ClientAbortException.class)
    public void handleClientAbort(ClientAbortException ex) {
        log.debug("Client aborted connection: {}", ex.getMessage());
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<ErrorResponse> handleIOException(IOException ex) {
        log.error("I/O error: {}", ex.getMessage(), ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "파일 처리 중 오류가 발생했습니다.", ErrorCode.IO_ERROR);
    }

    // 카카오 등 외부 API의 5xx 응답·연결 실패·타임아웃 — 우리 서버 결함이 아니므로 502로 구분해
    // 모니터링에서 내부 500과 섞이지 않게 한다. (4xx는 호출부에서 InvalidRequestException으로 변환)
    @ExceptionHandler(WebClientException.class)
    public ResponseEntity<ErrorResponse> handleUpstreamFailure(WebClientException ex) {
        log.warn("Upstream service call failed: {}", ex.getClass().getSimpleName());
        return body(HttpStatus.BAD_GATEWAY,
                "외부 서비스 연동 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", ErrorCode.SERVICE_UNAVAILABLE);
    }

    // S3 등 외부 스토리지 장애 — 외부 API와 동일하게 502로 구분한다(내부 500 아님).
    @ExceptionHandler(ExternalStorageException.class)
    public ResponseEntity<ErrorResponse> handleExternalStorageFailure(ExternalStorageException ex) {
        log.warn("External storage call failed: {}", ex.getMessage(), ex);
        return body(HttpStatus.BAD_GATEWAY,
                "파일 저장소 연동 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", ErrorCode.SERVICE_UNAVAILABLE);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound(NoResourceFoundException ex) {
        return body(HttpStatus.NOT_FOUND, "리소스를 찾을 수 없습니다.", ErrorCode.RESOURCE_NOT_FOUND);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception ex) {
        log.error("Unhandled exception: {}", ex.getMessage(), ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", ErrorCode.SERVER_ERROR);
    }

    private ResponseEntity<ErrorResponse> body(HttpStatus status, String message, ErrorCode code) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message, code));
    }
}
