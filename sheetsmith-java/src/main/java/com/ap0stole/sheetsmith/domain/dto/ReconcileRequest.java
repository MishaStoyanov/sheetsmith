package com.ap0stole.sheetsmith.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * Two tables to check against each other.
 *
 * @param tolerance  how far two sums may be apart and still agree; null means exactly equal
 * @param ignoreSign compare sizes only, for a statement that shows money out as negative
 */
public record ReconcileRequest(@NotNull @Valid Side left, @NotNull @Valid Side right,
                               @PositiveOrZero BigDecimal tolerance, boolean ignoreSign) {

    /**
     * @param sessionId the open document
     * @param sheet     the sheet's name
     * @param keys      letters of the columns to match by, in the same order on both sides
     * @param amount    letter of the column to add up and compare, or null to check presence only
     */
    public record Side(@NotBlank String sessionId, @NotBlank String sheet,
                       @NotEmpty @Size(max = 5) List<@NotBlank String> keys, String amount) {
    }
}
