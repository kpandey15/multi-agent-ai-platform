package io.github.kpandey15.agent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** One message in the conversation so far. */
public record Turn(@NotNull @Pattern(regexp = "user|assistant") String role, @NotBlank String content) {
}
