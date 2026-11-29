package com.example.restaurant_service.client;

import com.example.restaurant_service.config.KeycloakAdminProperties;
import com.example.restaurant_service.exception.KeycloakRoleAssignmentException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

/**
 * Minimal Keycloak Admin REST API client using a service-account client_credentials grant
 * to assign the RESTAURANT_OWNER realm role after application approval.
 */
@Component
@Slf4j
public class KeycloakAdminClient {

    private static final int MAX_ATTEMPTS = 3;

    private final KeycloakAdminProperties properties;
    private final RestClient restClient;

    public KeycloakAdminClient(KeycloakAdminProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(properties.getServerUrl())
                .build();
    }

    public void assignRestaurantOwnerRole(String keycloakUserId) {
        if (!properties.isEnabled()) {
            log.warn("Keycloak Admin integration is disabled; skipping role assignment for user {}", keycloakUserId);
            return;
        }
        if (properties.getClientSecret() == null || properties.getClientSecret().isBlank()) {
            throw new KeycloakRoleAssignmentException("Keycloak admin client secret is not configured");
        }

        RestClientException lastException = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                String accessToken = fetchServiceAccessToken();
                RoleRepresentation role = fetchRealmRole(accessToken, properties.getRestaurantOwnerRole());
                assignRealmRoleToUser(accessToken, keycloakUserId, role);
                log.info("Assigned role {} to user {} in Keycloak realm {}",
                        properties.getRestaurantOwnerRole(), keycloakUserId, properties.getRealm());
                return;
            } catch (RestClientException ex) {
                lastException = ex;
                log.warn("Attempt {}/{} failed assigning Keycloak role {} to user {}: {}",
                        attempt, MAX_ATTEMPTS, properties.getRestaurantOwnerRole(), keycloakUserId, ex.getMessage());
            }
        }

        throw new KeycloakRoleAssignmentException(
                "Failed to assign Keycloak role " + properties.getRestaurantOwnerRole()
                        + " to user " + keycloakUserId + " after " + MAX_ATTEMPTS + " attempts",
                lastException
        );
    }

    @SuppressWarnings("unchecked")
    private String fetchServiceAccessToken() {
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("grant_type", "client_credentials");
        formData.add("client_id", properties.getClientId());
        formData.add("client_secret", properties.getClientSecret());

        Map<String, Object> tokenResponse = restClient.post()
                .uri("/realms/{realm}/protocol/openid-connect/token", properties.getRealm())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formData)
                .retrieve()
                .body(Map.class);

        if (tokenResponse == null || !(tokenResponse.get("access_token") instanceof String token) || token.isBlank()) {
            throw new KeycloakRoleAssignmentException("Keycloak token endpoint returned no access token");
        }
        return token;
    }

    private RoleRepresentation fetchRealmRole(String accessToken, String roleName) {
        RoleRepresentation role = restClient.get()
                .uri("/admin/realms/{realm}/roles/{roleName}", properties.getRealm(), roleName)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(RoleRepresentation.class);

        if (role == null || role.id() == null || role.name() == null) {
            throw new KeycloakRoleAssignmentException("Keycloak role not found: " + roleName);
        }
        return role;
    }

    private void assignRealmRoleToUser(String accessToken, String userId, RoleRepresentation role) {
        restClient.post()
                .uri("/admin/realms/{realm}/users/{userId}/role-mappings/realm", properties.getRealm(), userId)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(List.of(role))
                .retrieve()
                .toBodilessEntity();
    }

    public record RoleRepresentation(String id, String name) {
    }
}
