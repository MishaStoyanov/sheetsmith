package com.ap0stole.sheetsmith.domain.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * @param id        what to apply or delete it by
 * @param name      what its owner called it
 * @param steps     each step in plain language
 * @param createdAt when it was saved
 */
public record RecipeDto(Long id, String name, List<String> steps, LocalDateTime createdAt) {
}
