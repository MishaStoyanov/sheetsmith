package com.ap0stole.sheetsmith.domain.dto;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import jakarta.validation.constraints.NotNull;

/** @param mode how much of every document the model may be given on this instance */
public record DataModeDto(@NotNull DataMode mode) {
}
