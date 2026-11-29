package com.example.restaurant_service.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "keycloak.admin")
@Getter
@Setter
public class KeycloakAdminProperties {

    private boolean enabled = true;
    private String serverUrl = "http://localhost:8080";
    private String realm = "quickmunch";
    private String clientId = "restaurant-service";
    private String clientSecret = "";
    private String restaurantOwnerRole = "RESTAURANT_OWNER";
}
