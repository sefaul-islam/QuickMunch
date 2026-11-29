package com.example.restaurant_service.service;

import com.example.restaurant_service.client.KeycloakAdminClient;
import com.example.restaurant_service.dto.request.CreateCategoryRequest;
import com.example.restaurant_service.dto.request.CreateFoodItemRequest;
import com.example.restaurant_service.dto.request.SubmitRestaurantApplicationRequest;
import com.example.restaurant_service.dto.request.UpdateApplicationStatusRequest;
import com.example.restaurant_service.dto.response.CategoryResponse;
import com.example.restaurant_service.dto.response.FoodItemResponse;
import com.example.restaurant_service.dto.response.RestaurantApplicationResponse;
import com.example.restaurant_service.entity.OutboxEvent;
import com.example.restaurant_service.entity.Restaurant;
import com.example.restaurant_service.enums.ApplicationStatus;
import com.example.restaurant_service.event.RestaurantApplicationEvent;
import com.example.restaurant_service.exception.ApplicationAlreadyApprovedException;
import com.example.restaurant_service.exception.InvalidApplicationStateException;
import com.example.restaurant_service.exception.MissingRejectionReasonException;
import com.example.restaurant_service.repository.CategoryRepository;
import com.example.restaurant_service.repository.FoodItemRepository;
import com.example.restaurant_service.repository.OutboxEventRepository;
import com.example.restaurant_service.repository.RestaurantApplicationRepository;
import com.example.restaurant_service.repository.RestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class RestaurantApplicationIntegrationTest {

    @Autowired
    private RestaurantApplicationService applicationService;

    @Autowired
    private RestaurantApplicationRepository applicationRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private FoodItemService foodItemService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private FoodItemRepository foodItemRepository;

    @MockitoBean
    private KeycloakAdminClient keycloakAdminClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @TestConfiguration
    static class InMemoryCacheTestConfig {
        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new ConcurrentMapCacheManager(
                    "restaurants", "restaurant_foods", "restaurant_food", "restaurant_categories");
        }
    }

    @BeforeEach
    void cleanDatabase() {
        outboxEventRepository.deleteAll();
        foodItemRepository.deleteAll();
        categoryRepository.deleteAll();
        applicationRepository.deleteAll();
        restaurantRepository.deleteAll();
        reset(keycloakAdminClient, rabbitTemplate);
    }

    private SubmitRestaurantApplicationRequest sampleRequest(String name) {
        return new SubmitRestaurantApplicationRequest(
                name,
                "Small-batch kitchen",
                "42 Market Street",
                "+1 555-3344",
                "owner@example.com",
                "Italian",
                "restaurant-applications/kc-applicant-1/logo.png"
        );
    }

    @Test
    @DisplayName("Full approval workflow creates Restaurant, assigns Keycloak role, and publishes events after commit")
    void fullApprovalWorkflow_createsRestaurantAndPublishesEventsAfterCommit() {
        RestaurantApplicationResponse submitted =
                applicationService.submitApplication(sampleRequest("Trattoria Roma"), "kc-applicant-1");
        assertEquals(ApplicationStatus.PENDING, submitted.status());

        ArgumentCaptor<RestaurantApplicationEvent> submittedEventCaptor =
                ArgumentCaptor.forClass(RestaurantApplicationEvent.class);
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("restaurant.exchange"),
                eq("restaurant.application.submitted"),
                submittedEventCaptor.capture(),
                any(MessagePostProcessor.class)
        );
        assertEquals(submitted.id(), submittedEventCaptor.getValue().applicationId());
        assertEquals(ApplicationStatus.PENDING, submittedEventCaptor.getValue().status());

        RestaurantApplicationResponse underReview =
                applicationService.moveToUnderReview(submitted.id(), "kc-admin-1");
        assertEquals(ApplicationStatus.UNDER_REVIEW, underReview.status());

        RestaurantApplicationResponse approved = applicationService.updateStatus(
                submitted.id(),
                new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null),
                "kc-admin-1"
        );

        assertEquals(ApplicationStatus.APPROVED, approved.status());
        assertNotNull(approved.restaurantId());
        assertTrue(approved.roleAssigned());
        assertEquals("kc-admin-1", approved.reviewedBy());

        Restaurant createdRestaurant = restaurantRepository.findById(approved.restaurantId()).orElseThrow();
        assertEquals("kc-applicant-1", createdRestaurant.getOwnerId());
        assertEquals("Trattoria Roma", createdRestaurant.getName());
        assertEquals("restaurant-applications/kc-applicant-1/logo.png", createdRestaurant.getImageUrl());
        assertTrue(createdRestaurant.getIsActive());
        assertFalse(createdRestaurant.getIsOpen());

        verify(keycloakAdminClient, times(1)).assignRestaurantOwnerRole("kc-applicant-1");

        ArgumentCaptor<RestaurantApplicationEvent> approvedEventCaptor =
                ArgumentCaptor.forClass(RestaurantApplicationEvent.class);
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("restaurant.exchange"),
                eq("restaurant.application.approved"),
                approvedEventCaptor.capture(),
                any(MessagePostProcessor.class)
        );
        assertEquals(approved.restaurantId(), approvedEventCaptor.getValue().restaurantId());
        assertEquals(ApplicationStatus.APPROVED, approvedEventCaptor.getValue().status());

        List<OutboxEvent> outboxEvents = outboxEventRepository.findAll();
        assertEquals(2, outboxEvents.size());
        assertTrue(outboxEvents.stream().allMatch(OutboxEvent::isPublished));
    }

    @Test
    @DisplayName("Rejection stores reason, publishes rejected event, creates no restaurant, and blocks later approval")
    void rejectionWorkflow_blocksApprovalAndCreatesNoRestaurant() {
        RestaurantApplicationResponse submitted =
                applicationService.submitApplication(sampleRequest("Saffron Kitchen"), "kc-applicant-1");

        assertThrows(MissingRejectionReasonException.class, () ->
                applicationService.updateStatus(
                        submitted.id(),
                        new UpdateApplicationStatusRequest(ApplicationStatus.REJECTED, ""),
                        "kc-admin-1"
                ));

        RestaurantApplicationResponse rejected = applicationService.updateStatus(
                submitted.id(),
                new UpdateApplicationStatusRequest(ApplicationStatus.REJECTED, "Missing health certificate"),
                "kc-admin-1"
        );

        assertEquals(ApplicationStatus.REJECTED, rejected.status());
        assertEquals("Missing health certificate", rejected.rejectionReason());
        assertNull(rejected.restaurantId());
        assertEquals(0, restaurantRepository.count());
        verifyNoInteractions(keycloakAdminClient);

        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("restaurant.exchange"),
                eq("restaurant.application.rejected"),
                any(RestaurantApplicationEvent.class),
                any(MessagePostProcessor.class)
        );

        assertThrows(InvalidApplicationStateException.class, () ->
                applicationService.updateStatus(
                        submitted.id(),
                        new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null),
                        "kc-admin-1"
                ));

        // Applicant can submit a new application after rejection
        RestaurantApplicationResponse reapplied =
                applicationService.submitApplication(sampleRequest("Saffron Kitchen II"), "kc-applicant-1");
        assertEquals(ApplicationStatus.PENDING, reapplied.status());
        assertNotEquals(submitted.id(), reapplied.id());
    }

    @Test
    @DisplayName("Concurrent approval attempts create only one Restaurant and reject duplicate approval")
    void concurrentApprovalAttempts_createSingleRestaurantOnly() throws Exception {
        RestaurantApplicationResponse submitted =
                applicationService.submitApplication(sampleRequest("Concurrent Grill"), "kc-applicant-1");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        var task1 = pool.submit(() -> {
            ready.countDown();
            start.await();
            return applicationService.updateStatus(
                    submitted.id(),
                    new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null),
                    "kc-admin-1"
            );
        });
        var task2 = pool.submit(() -> {
            ready.countDown();
            start.await();
            return applicationService.updateStatus(
                    submitted.id(),
                    new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null),
                    "kc-admin-2"
            );
        });

        ready.await();
        start.countDown();

        int successes = 0;
        int failures = 0;
        for (Future<RestaurantApplicationResponse> future : List.of(task1, task2)) {
            try {
                future.get();
                successes++;
            } catch (Exception ex) {
                failures++;
            }
        }
        pool.shutdown();

        assertEquals(1, successes);
        assertEquals(1, failures);
        assertEquals(1L, restaurantRepository.count());
        verify(keycloakAdminClient, times(1)).assignRestaurantOwnerRole("kc-applicant-1");

        // Subsequent approval attempt also throws ApplicationAlreadyApprovedException
        assertThrows(ApplicationAlreadyApprovedException.class, () ->
                applicationService.updateStatus(
                        submitted.id(),
                        new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null),
                        "kc-admin-1"
                ));
    }

    @Test
    @DisplayName("Existing category and food management flows work on restaurant created via approval")
    void existingCategoryAndFoodManagement_workOnApprovedRestaurant() {
        RestaurantApplicationResponse submitted =
                applicationService.submitApplication(sampleRequest("Harvest Table"), "kc-applicant-1");
        RestaurantApplicationResponse approved = applicationService.updateStatus(
                submitted.id(),
                new UpdateApplicationStatusRequest(ApplicationStatus.APPROVED, null),
                "kc-admin-1"
        );

        CategoryResponse category = categoryService.createCategory(
                approved.restaurantId(),
                new CreateCategoryRequest("Mains", "Main courses"),
                "kc-applicant-1"
        );
        FoodItemResponse food = foodItemService.createFoodItem(
                approved.restaurantId(),
                new CreateFoodItemRequest(category.id(), "Herb Risotto", "Creamy arborio rice",
                        new BigDecimal("18.50"), null),
                "kc-applicant-1"
        );

        assertEquals("Harvest Table", restaurantRepository.findById(approved.restaurantId()).orElseThrow().getName());
        assertEquals("Herb Risotto", food.name());
        assertEquals(1, foodItemService.getFoodItems(approved.restaurantId()).size());
    }
}
