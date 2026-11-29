package com.example.restaurant_service.service;

import com.example.restaurant_service.dto.response.UploadUrlResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class S3ServiceTest {

    @Mock
    private S3Presigner presigner;

    private S3Service s3Service;

    @BeforeEach
    void setUp() {
        s3Service = new S3Service(presigner);
        ReflectionTestUtils.setField(s3Service, "bucket", "quickmunch-test-bucket");
    }

    @Test
    void generateApplicationLogoUploadUrl_validType_returnsApplicantScopedKey() throws Exception {
        PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
        when(presigned.url()).thenReturn(URI.create("https://s3.example.com/presigned").toURL());
        when(presigner.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(presigned);

        UploadUrlResponse response = s3Service.generateApplicationLogoUploadUrl("kc-user-1", "image/png");

        assertEquals("https://s3.example.com/presigned", response.uploadUrl());
        assertTrue(response.objectKey().startsWith("restaurant-applications/kc-user-1/"));
        assertTrue(response.objectKey().endsWith(".png"));
    }

    @Test
    void generateUploadUrl_existingRestaurantFlow_stillWorks() throws Exception {
        PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
        when(presigned.url()).thenReturn(URI.create("https://s3.example.com/rest-presigned").toURL());
        when(presigner.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(presigned);

        UploadUrlResponse response = s3Service.generateUploadUrl(42L, "image/jpeg");

        assertTrue(response.objectKey().startsWith("restaurants/42/"));
        assertTrue(response.objectKey().endsWith(".jpg"));
    }

    @Test
    void validateLogoKey_validApplicantKey_succeeds() {
        String key = "restaurant-applications/kc-user-1/logo-123.webp";
        assertEquals(key, s3Service.validateAndNormalizeApplicationLogoKey("kc-user-1", "  " + key + "  "));
        assertNull(s3Service.validateAndNormalizeApplicationLogoKey("kc-user-1", "   "));
    }

    @Test
    void validateLogoKey_otherApplicantOrUrlOrTraversal_throwsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () ->
                s3Service.validateAndNormalizeApplicationLogoKey("kc-user-1",
                        "restaurant-applications/other-user/logo.png"));
        assertThrows(IllegalArgumentException.class, () ->
                s3Service.validateAndNormalizeApplicationLogoKey("kc-user-1",
                        "https://evil.com/logo.png"));
        assertThrows(IllegalArgumentException.class, () ->
                s3Service.validateAndNormalizeApplicationLogoKey("kc-user-1",
                        "restaurant-applications/kc-user-1/../other/logo.png"));
        assertThrows(IllegalArgumentException.class, () ->
                s3Service.validateAndNormalizeApplicationLogoKey("kc-user-1",
                        "restaurant-applications/kc-user-1/script.exe"));
    }
}
