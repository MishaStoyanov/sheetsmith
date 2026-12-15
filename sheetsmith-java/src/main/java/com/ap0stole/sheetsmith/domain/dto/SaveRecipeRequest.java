package com.ap0stole.sheetsmith.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SaveRecipeRequest(
        @NotBlank String sessionId,
        @NotBlank @Size(max = 120) String name,
        @NotEmpty @Size(max = 100) List<PlanStepDto> steps
) {
}
