package com.ap0stole.sheetsmith.domain.dto;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Replaces what the model may read of a document.
 *
 * @param mode   how much of the visible data it may be given
 * @param hidden the columns it may not read at all; an empty list hides none
 */
public record DataAccessRequest(@NotNull DataMode mode, @NotNull @Size(max = 500) List<@Valid @NotNull Hidden> hidden) {

    /**
     * @param sheet  the sheet's name
     * @param column the column's title, or null for the whole sheet
     */
    public record Hidden(@NotBlank String sheet, String column) {
    }
}
