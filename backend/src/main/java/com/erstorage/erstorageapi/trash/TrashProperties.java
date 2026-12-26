package com.erstorage.erstorageapi.trash;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** erstorage.trash in application.yaml. retention: how long things stay in the trash before they are deleted. */
@Validated
@ConfigurationProperties(prefix = "erstorage.trash")
public record TrashProperties(
        @NotNull Duration retention
) {
}
