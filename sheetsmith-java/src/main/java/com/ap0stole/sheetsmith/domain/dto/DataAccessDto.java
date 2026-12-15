package com.ap0stole.sheetsmith.domain.dto;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.HiddenColumn;

import java.util.List;

/**
 * What the model may read of a document, against what the document holds now.
 *
 * @param mode    how much of the visible data it may be given. Set for the whole instance, shown here so
 *                that a refusal can be explained
 * @param sheets  every sheet with its titled columns
 * @param missing hidden columns that are no longer where they were. Until the choice is made again,
 *                their sheets are closed to the model entirely
 */
public record DataAccessDto(DataMode mode, List<SheetAccess> sheets, List<HiddenColumn> missing) {

    /**
     * @param name    the sheet
     * @param closed  nothing on it may be read
     * @param columns the columns that have a title, left to right
     */
    public record SheetAccess(String name, boolean closed, List<ColumnAccess> columns) {
    }

    /**
     * @param name     the column's title
     * @param letter   where it is now
     * @param hidden   whether the person keeps its values from the model
     * @param personal the kind of data about people it seems to hold, or null
     * @param locked   kept from the model by the instance, because it is personal and the model is in
     *                 the cloud
     */
    public record ColumnAccess(String name, String letter, boolean hidden, String personal, boolean locked) {
    }
}
