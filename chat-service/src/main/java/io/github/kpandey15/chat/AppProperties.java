package io.github.kpandey15.chat;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @NotNull @Size(min = 32, message = "JWT_SECRET must be at least 32 characters") String jwtSecret,
        @NotNull Duration tokenTtl,
        @NotNull URI agentServiceUrl,
        @Min(1) int historySize) {
}
