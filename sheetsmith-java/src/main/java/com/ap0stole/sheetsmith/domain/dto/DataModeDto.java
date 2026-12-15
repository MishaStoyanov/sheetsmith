package com.ap0stole.sheetsmith.domain.dto;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import jakarta.validation.constraints.NotNull;

/**
 * @param mode             how much of every document the model may be given on this instance
 * @param hidePersonalData keep columns that look like data about people from a cloud model
 */
public record DataModeDto(@NotNull DataMode mode, @NotNull Boolean hidePersonalData) {
}
