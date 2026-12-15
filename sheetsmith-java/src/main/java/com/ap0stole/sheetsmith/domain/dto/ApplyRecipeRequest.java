package com.ap0stole.sheetsmith.domain.dto;

import jakarta.validation.constraints.NotBlank;

public record ApplyRecipeRequest(@NotBlank String sessionId) {
}
