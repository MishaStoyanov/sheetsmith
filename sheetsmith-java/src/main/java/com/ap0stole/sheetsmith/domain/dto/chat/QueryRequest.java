package com.ap0stole.sheetsmith.domain.dto.chat;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * @param tool a read-only tool, e.g. GET_SCHEMA or RUN_SQL
 * @param args its arguments, as the chat would give them
 */
public record QueryRequest(@NotBlank String tool, Map<String, Object> args) {
}
