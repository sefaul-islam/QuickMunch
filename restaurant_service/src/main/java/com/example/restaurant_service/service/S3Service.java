package com.example.restaurant_service.service;

import com.example.restaurant_service.dto.response.UploadUrlResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class S3Service {

    private static final String APPLICATION_LOGO_PREFIX = "restaurant-applications/";
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");

    private final S3Presigner presigner;

    @Value("${aws.s3.bucket}")
    private String bucket;

    public UploadUrlResponse generateUploadUrl(
            Long restaurantId,
            String contentType
    ) {
        String extension = resolveImageExtension(contentType);
        String objectKey = "restaurants/" + restaurantId + "/" + UUID.randomUUID() + "." + extension;
        return createPresignedUploadUrl(objectKey, contentType);
    }

    public UploadUrlResponse generateApplicationLogoUploadUrl(
            String applicantId,
            String contentType
    ) {
        if (applicantId == null || applicantId.isBlank()) {
            throw new IllegalArgumentException("Applicant ID is required");
        }
        String extension = resolveImageExtension(contentType);
        String objectKey = APPLICATION_LOGO_PREFIX + applicantId + "/" + UUID.randomUUID() + "." + extension;
        return createPresignedUploadUrl(objectKey, contentType);
    }

    /**
     * Ensures an optional application logo object key strictly belongs to the authenticated applicant
     * and matches the S3 key convention without allowing URLs or path traversal.
     */
    public String validateAndNormalizeApplicationLogoKey(String applicantId, String logoObjectKey) {
        if (logoObjectKey == null || logoObjectKey.isBlank()) {
            return null;
        }
        String trimmed = logoObjectKey.trim();
        if (trimmed.contains("://") || trimmed.contains("..") || trimmed.startsWith("/")) {
            throw new IllegalArgumentException("Invalid logo object key format");
        }
        String expectedPrefix = APPLICATION_LOGO_PREFIX + applicantId + "/";
        if (!trimmed.startsWith(expectedPrefix) || trimmed.length() <= expectedPrefix.length()) {
            throw new IllegalArgumentException("Logo object key must belong to the authenticated applicant");
        }
        String fileSegment = trimmed.substring(expectedPrefix.length());
        if (fileSegment.contains("/")) {
            throw new IllegalArgumentException("Invalid logo object key structure");
        }
        String lower = fileSegment.toLowerCase();
        boolean validExtension = ALLOWED_EXTENSIONS.stream().anyMatch(lower::endsWith);
        if (!validExtension) {
            throw new IllegalArgumentException("Unsupported logo image extension");
        }
        return trimmed;
    }

    private String resolveImageExtension(String contentType) {
        if (contentType == null || !List.of("image/jpeg", "image/png", "image/webp").contains(contentType)) {
            throw new IllegalArgumentException("Unsupported image type");
        }
        return switch (contentType) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> throw new IllegalArgumentException("Unsupported image type");
        };
    }

    private UploadUrlResponse createPresignedUploadUrl(String objectKey, String contentType) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(contentType)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(5))
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest presignedRequest = presigner.presignPutObject(presignRequest);

        return new UploadUrlResponse(
                presignedRequest.url().toString(),
                objectKey
        );
    }
}
