package com.feple.feple_backend.certification.controller;

import com.feple.feple_backend.certification.dto.CertificationRatingRequestDto;
import com.feple.feple_backend.certification.dto.CertificationRequestDto;
import com.feple.feple_backend.certification.dto.CertificationResponseDto;
import com.feple.feple_backend.certification.service.FestivalCertificationService;
import com.feple.feple_backend.certification.service.FestivalReviewReportService;
import com.feple.feple_backend.certification.service.FestivalReviewService;
import com.feple.feple_backend.file.ImageUploadPolicy;
import com.feple.feple_backend.file.dto.S3PresignedUrlResult;
import com.feple.feple_backend.global.ValidationMessages;
import com.feple.feple_backend.global.dto.ReportSubmitRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "페스티벌 인증", description = "페스티벌 참여 인증 제출·조회")
@RestController
@RequiredArgsConstructor
@RequestMapping("/certifications")
public class FestivalCertificationController {

    private final FestivalCertificationService certificationService;
    private final FestivalReviewService reviewService;
    private final FestivalReviewReportService reviewReportService;

    @PostMapping("/presign")
    public S3PresignedUrlResult presign(
            @Valid @RequestBody PresignRequest req,
            @AuthenticationPrincipal Long userId
    ) {
        String ext = ImageUploadPolicy.assertAllowed(req.extension(), req.contentType());
        return certificationService.generateUploadUrl(userId, ext, req.contentType());
    }

    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping
    public CertificationResponseDto submit(
            @Valid @RequestBody CertificationRequestDto req,
            @AuthenticationPrincipal Long userId
    ) {
        return certificationService.submit(userId, req.festivalId(), req.photoKey());
    }

    @GetMapping
    public List<CertificationResponseDto> myCertifications(
            @AuthenticationPrincipal Long userId
    ) {
        return certificationService.getMyCertifications(userId);
    }

    @GetMapping("/approved-festivals")
    public List<Long> myApprovedFestivalIds(
            @AuthenticationPrincipal Long userId
    ) {
        return certificationService.getApprovedFestivalIds(userId);
    }

    @GetMapping("/cert-state")
    public Map<String, Object> getMyCertState(
            @RequestParam Long festivalId,
            @AuthenticationPrincipal Long userId
    ) {
        return certificationService.getCertDetail(userId, festivalId);
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PutMapping("/{id}/rating")
    public void submitRating(
            @PathVariable Long id,
            @Valid @RequestBody CertificationRatingRequestDto req,
            @AuthenticationPrincipal Long userId
    ) {
        reviewService.submitRating(userId, id, req);
    }

    @GetMapping("/festival/{festivalId}/rating")
    public Map<String, Object> getFestivalRating(@PathVariable Long festivalId) {
        return Map.of(
                "averageRating", reviewService.getAverageRating(festivalId),
                "ratingCount", reviewService.getRatingCount(festivalId)
        );
    }

    @GetMapping("/festival/{festivalId}/reviews")
    public Map<String, Object> getFestivalReviews(
            @PathVariable Long festivalId,
            @RequestParam(defaultValue = "0") int page,
            Authentication authentication
    ) {
        Long userId = (authentication != null) ? (Long) authentication.getPrincipal() : null;
        return reviewService.getFestivalReviewsPage(festivalId, page, userId);
    }

    @PostMapping("/{id}/review-like")
    public Map<String, Object> toggleReviewLike(
            @PathVariable Long id,
            @AuthenticationPrincipal Long userId
    ) {
        boolean liked = reviewService.toggleReviewLike(userId, id);
        return Map.of("liked", liked);
    }

    // 후기에는 작성자 프로필로 가는 길이 없어 앱에서 차단할 수 없다 — 신고가 유일한 조치 경로
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping("/{id}/review-report")
    public void reportReview(
            @PathVariable Long id,
            @Valid @RequestBody ReportSubmitRequest body,
            @AuthenticationPrincipal Long userId
    ) {
        reviewReportService.submitReport(id, userId, body);
    }

    public record PresignRequest(
            @NotBlank(message = ValidationMessages.CONTENT_TYPE_REQUIRED) String contentType,
            @NotBlank(message = ValidationMessages.FILE_EXTENSION_REQUIRED) String extension
    ) {}
}
