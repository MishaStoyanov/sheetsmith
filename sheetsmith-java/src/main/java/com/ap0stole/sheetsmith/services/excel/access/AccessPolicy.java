package com.ap0stole.sheetsmith.services.excel.access;

import com.ap0stole.sheetsmith.domain.enums.DataMode;

import java.util.List;

/**
 * What the person allows the model to be given from one document.
 *
 * @param hidden columns the model must not read, whatever the mode
 */
public record AccessPolicy(DataMode mode, List<HiddenColumn> hidden) {

    public static final AccessPolicy OPEN = new AccessPolicy(DataMode.FULL, List.of());

    /**
     * A column is named by its title, not its letter: inserting a column to the left moves every
     * letter, and a policy that kept the letter would start hiding the neighbour.
     *
     * @param column the title, or null for the whole sheet
     */
    public record HiddenColumn(String sheet, String column) {
    }

    public AccessPolicy {
        mode = mode == null ? DataMode.FULL : mode;
        hidden = hidden == null ? List.of() : List.copyOf(hidden);
    }

    public boolean isOpen() {
        return mode == DataMode.FULL && hidden.isEmpty();
    }
}
