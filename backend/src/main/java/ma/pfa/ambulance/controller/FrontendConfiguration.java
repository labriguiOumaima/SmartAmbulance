package ma.pfa.ambulance.controller;

import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class FrontendConfiguration implements WebMvcConfigurer {

    private final String[] origins;

    public FrontendConfiguration(
            @Value("${app.frontend-origins}")
            String origins
    ) {
        this.origins = Arrays.stream(origins.split(","))
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods(
                        "GET", "POST", "PUT",
                        "PATCH", "DELETE", "OPTIONS"
                )
                .allowedHeaders(
                        "Content-Type",
                        "X-CSRF-TOKEN"
                )
                .allowCredentials(true);
    }
}