package com.ap0stole.sheetsmith.services.excel;

import com.ap0stole.sheetsmith.requests.ActionStep;
import com.ap0stole.sheetsmith.requests.AutomationRequest;
import com.ap0stole.sheetsmith.domain.entity.ActionResult;
import com.ap0stole.sheetsmith.domain.entity.JobRecord;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExcelAutomationServiceTest {

    @Test
    void aFailedStepIsNotDescribedAsDone(@TempDir Path dir) throws Exception {
        ActionRegistry registry = mock(ActionRegistry.class);
        ActionHandler handler = mock(ActionHandler.class);
        when(registry.find("BREAK")).thenReturn(handler);
        when(handler.execute(any(), any())).thenThrow(new IllegalArgumentException("no"));
        when(registry.describe(eq("BREAK"), any())).thenReturn("Broke it");
        when(registry.describe(eq("BREAK"), any(), eq(StepTense.IMPERATIVE))).thenReturn("Break it");
        Path input = dir.resolve("in.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(input)) {
            workbook.createSheet("S");
            workbook.write(out);
        }
        ActionStep step = new ActionStep();
        step.setType("BREAK");
        AutomationRequest plan = new AutomationRequest();
        plan.setActions(List.of(step));

        List<ActionResult> results = new ExcelAutomationService(registry)
                .applyChanges(input.toString(), dir.resolve("out.xlsx").toString(), plan, new JobRecord(),
                        com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.OPEN);

        assertThat(results).singleElement()
                .extracting(ActionResult::getDescription).isEqualTo("Break it");
    }
}
