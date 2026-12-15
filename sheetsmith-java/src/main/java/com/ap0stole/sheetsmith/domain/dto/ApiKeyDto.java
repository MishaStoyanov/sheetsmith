package com.ap0stole.sheetsmith.domain.dto;

import java.time.LocalDateTime;

/**
 * @param prefix     how the key starts, to tell one from another
 * @param lastUsedAt to within an hour; null when it has not been used
 * @param key        the key itself, only in the answer that creates it
 */
public record ApiKeyDto(Long id, String name, String prefix, LocalDateTime createdAt, LocalDateTime lastUsedAt, String key) {
}
