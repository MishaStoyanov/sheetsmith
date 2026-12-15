package com.ap0stole.sheetsmith.domain.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Replaces what is kept from the model in one document.
 *
 * @param hidden the columns it may not read at all; an empty list hides none
 */
public record DataAccessRequest(@NotNull @Size(max = 500) List<@Valid @NotNull Hidden> hidden) {

    /**
     * @param sheet  the sheet's name
     * @param column the column's title, or null for the whole sheet
     */
    public record Hidden(@NotBlank String sheet,
                         @Pattern(regexp = "(?!\\(column [A-Z]{1,3}\\)$).*", message = "a column is hidden by its title") String column) {
    }
}
