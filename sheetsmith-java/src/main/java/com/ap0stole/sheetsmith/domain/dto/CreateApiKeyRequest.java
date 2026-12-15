package com.ap0stole.sheetsmith.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param name what will use it, so that it can be recognised later */
public record CreateApiKeyRequest(@NotBlank @Size(max = 80) String name) {
}
