package com.ap0stole.sheetsmith.services.recipe;

import com.ap0stole.sheetsmith.domain.dto.PlanStepDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecipeRemapperTest {

    private static final SheetShape SAVED = shape("Jan", 8, "Customer", "Amount", "Status");

    @Test
    @DisplayName("same layout, more rows: ranges that ran to the end still do")
    void moreRows() {
        Map<String, Object> out = remap(shape("Jan", 20, "Customer", "Amount", "Status"),
                Map.of("range", "B2:B9", "formula", "SUM(B2:B9)", "cell", "B10", "sheetName", "Jan"));

        assertThat(out).containsEntry("range", "B2:B21").containsEntry("formula", "SUM(B2:B21)")
                .containsEntry("cell", "B22");
    }

    @Test
    @DisplayName("columns in another order are found by title, and a renamed sheet by position")
    void reordered() {
        Map<String, Object> out = remap(shape("Feb", 8, "Status", "Customer", "Amount"),
                Map.of("range", "B2:B9", "columnIndex", 1, "sheetName", "Jan",
                        "formula", "COUNTIF(C2:C9,\"B2:B9\")"));

        assertThat(out).containsEntry("range", "C2:C9").containsEntry("columnIndex", 2)
                .containsEntry("sheetName", "Feb").containsEntry("formula", "COUNTIF(A2:A9,\"B2:B9\")");
    }

    @Test
    void theWholeTableStaysTheWholeTableAndANewColumnStaysAfterIt() {
        Map<String, Object> out = remap(shape("Jan", 8, "Customer", "Region", "Amount", "Status"),
                Map.of("range", "A1:C1", "cell", "D2"));

        assertThat(out).containsEntry("range", "A1:D1").containsEntry("cell", "E2");
    }

    @Test
    void aCountOfColumnsIsNotAReference() {
        Map<String, Object> out = remap(shape("Jan", 8, "Status", "Customer", "Amount"),
                Map.of("rows", 1, "columns", 0));

        assertThat(out).containsEntry("rows", 1).containsEntry("columns", 0);
    }

    @Test
    void aMissingColumnIsRefusedByName() {
        assertThatThrownBy(() -> remap(shape("Jan", 8, "Customer", "Status"), Map.of("range", "B2:B9")))
                .isInstanceOf(RecipeRemapper.DoesNotFit.class).hasMessageContaining("Amount");
    }

    @Test
    void aKeyThatCannotBeMovedIsRefused() {
        assertThatThrownBy(() -> remap(shape("Jan", 8, "Status", "Customer", "Amount"),
                Map.of("valueColumn", "B"))).isInstanceOf(RecipeRemapper.DoesNotFit.class);
    }

    private static Map<String, Object> remap(SheetShape current, Map<String, Object> properties) {
        return new RecipeRemapper(List.of(SAVED), List.of(current))
                .remap(List.of(new PlanStepDto(0, "FORMAT_CELLS", properties, "x")))
                .getFirst().properties();
    }

    private static SheetShape shape(String name, int lastRow, String... titles) {
        return new SheetShape(name, 0, lastRow, List.of(titles));
    }
}
