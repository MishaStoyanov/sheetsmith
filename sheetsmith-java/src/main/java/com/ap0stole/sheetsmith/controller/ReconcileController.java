package com.ap0stole.sheetsmith.controller;

import com.ap0stole.sheetsmith.domain.dto.ReconcileRequest;
import com.ap0stole.sheetsmith.services.ReconcileService;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Both documents are opened like any other, so the caller must be allowed to see each of them. */
@Tag(name = "Compare", description = "Two documents checked against each other: what agrees, what is missing, where the sums differ. No model is called and neither document changes.")
@RestController
@RequestMapping("/api/reconcile")
@RequiredArgsConstructor
public class ReconcileController {

    private final ReconcileService reconcile;

    @PreAuthorize("@access.maySeeSession(#left) and @access.maySeeSession(#right)")
    @Operation(summary = "What the two documents hold, and how they seem to match",
            description = "Sheets and columns of both, with the key and amount columns whose values agree best.")
    @GetMapping("/suggest")
    public Reconciler.Suggestion suggest(@RequestParam String left, @RequestParam String right) {
        return reconcile.suggest(left, right);
    }

    @PreAuthorize("@access.maySeeSession(#request.left().sessionId()) and @access.maySeeSession(#request.right().sessionId())")
    @Operation(summary = "Compare",
            description = "Rows with the same key are added up before they are compared. At most 200 entries of each kind are listed; the counts are complete.")
    @PostMapping
    public Reconciler.Result compare(@RequestBody @Valid ReconcileRequest request) {
        return reconcile.compare(request);
    }

    @PreAuthorize("@access.maySeeSession(#request.left().sessionId()) and @access.maySeeSession(#request.right().sessionId())")
    @Operation(summary = "The whole comparison as a workbook")
    @PostMapping("/report")
    public ResponseEntity<byte[]> report(@RequestBody @Valid ReconcileRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("comparison.xlsx").build());
        return ResponseEntity.ok().headers(headers).body(reconcile.report(request));
    }
}
