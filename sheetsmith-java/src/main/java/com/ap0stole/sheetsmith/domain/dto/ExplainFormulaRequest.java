package com.ap0stole.sheetsmith.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Which formula to explain.
 *
 * @param sheet the sheet's name
 * @param cell  its address, e.g. "D2"
 */
public record ExplainFormulaRequest(@NotBlank String sheet, @NotBlank @Pattern(regexp = "[A-Za-z]{1,3}\\d{1,7}") String cell) {
}
