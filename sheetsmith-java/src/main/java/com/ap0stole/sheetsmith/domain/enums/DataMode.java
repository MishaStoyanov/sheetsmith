package com.ap0stole.sheetsmith.domain.enums;

/** How much of a document's cell data the model may be given. Ordered from most to least. */
public enum DataMode {

    /** What each step returns: values, rows, query results. */
    FULL,

    /** Sums, averages and counts over enough rows that no single one can be read off them. */
    TOTALS,

    /** Names, column titles, ranges, types and formulas; nothing read out of a data cell. */
    STRUCTURE
}
