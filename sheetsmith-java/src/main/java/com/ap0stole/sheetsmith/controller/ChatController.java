package com.ap0stole.sheetsmith.controller;

import com.ap0stole.sheetsmith.domain.dto.ExplainFormulaRequest;
import com.ap0stole.sheetsmith.services.FormulaService;
import com.ap0stole.sheetsmith.services.excel.audit.FormulaAudit;
import com.ap0stole.sheetsmith.domain.dto.DataAccessDto;
import com.ap0stole.sheetsmith.domain.dto.DataAccessRequest;
import com.ap0stole.sheetsmith.services.DataAccessService;
import com.ap0stole.sheetsmith.services.excel.RevisionDiff;
import com.ap0stole.sheetsmith.services.excel.query.HealthCheck;
import com.ap0stole.sheetsmith.domain.dto.DocumentSessionDto;
import com.ap0stole.sheetsmith.domain.dto.chat.*;
import com.ap0stole.sheetsmith.services.DocumentSessionService;
import com.ap0stole.sheetsmith.services.chat.ManualEditService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * A session and its working copy: upload, describe, download, hand-edit, undo, delete.
 * <p>
 * <strong>Every handler that takes a session id is guarded by it.</strong> None of them were: an id
 * was enough to read, edit, revert or download somebody else's document. The rule sits on the
 * handlers rather than deeper because a job continues on a virtual thread that carries no security
 * context — asking there would answer "nobody" and refuse the caller their own work.
 * <p>
 * Despite the path, this is <em>not</em> the chat — it is the shared document workspace, and the
 * improve flow uploads into it and reads its revisions. The two endpoints that actually talk to a
 * model live in {@link ChatMessageController}, which disappears when the chat is turned off; these
 * stay, because without them there is no product. The path is historical, from when the chat
 * introduced sessions.
 */
@Slf4j
@Tag(name = "Sessions", description = "A spreadsheet open on a desk: upload, describe, download, hand-edit, undo. Despite the path, this is the shared document workspace rather than the chat.")
@RestController
@RequestMapping("/api/chat/sessions")
@RequiredArgsConstructor
public class ChatController {

    private static final String XLSX_MIME =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final DocumentSessionService sessionService;
    private final ManualEditService manualEditService;
    private final DataAccessService dataAccess;
    private final FormulaService formulas;

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "Open a document",
            description = "Uploads a workbook and starts a session: a working copy with a revision chain, which both the chat and the improve flow write to.")
    @PostMapping
    public ResponseEntity<DocumentSessionDto> create(@RequestParam("file") MultipartFile file) throws IOException {
        return ResponseEntity.ok(sessionService.create(file));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Describe the document",
            description = "Sheets, schema, current revision. Somebody else’s session is refused.")
    @ApiResponse(responseCode = "404", description = "No such session, or it has expired — the nightly cleanup removes documents left idle.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @GetMapping("/{sessionId}")
    public ResponseEntity<DocumentSessionDto> get(@PathVariable String sessionId) {
        return ResponseEntity.ok(sessionService.describe(sessionId));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "The conversation so far",
            description = "Each answer carries the chain of steps that produced it.")
    @ApiResponse(responseCode = "404", description = "No such session, or it has expired.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @GetMapping("/{sessionId}/messages")
    public ResponseEntity<List<ChatMessageDto>> history(@PathVariable String sessionId) {
        return ResponseEntity.ok(sessionService.history(sessionId));
    }

    /** The current working copy — the frontend re-fetches this whenever a turn changed the sheet. */
    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Compare two revisions",
            description = "Cells whose content or look differ, by position; at most 200 are listed.")
    @GetMapping("/{sessionId}/diff")
    public ResponseEntity<RevisionDiff.Result> diff(@PathVariable String sessionId,
                                                    @RequestParam int from, @RequestParam int to) {
        return ResponseEntity.ok(sessionService.diff(sessionId, from, to));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Check the document's health",
            description = "What looks wrong in the current revision: numbers stored as text, mixed spellings, duplicates and the like. No model is called.")
    @GetMapping("/{sessionId}/health")
    public ResponseEntity<List<HealthCheck.Finding>> health(@PathVariable String sessionId) {
        return ResponseEntity.ok(sessionService.health(sessionId));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "What the AI may read of the document",
            description = "The mode is the instance's own and is changed in the settings; the hidden columns belong to this document.")
    @GetMapping("/{sessionId}/access")
    public ResponseEntity<DataAccessDto> access(@PathVariable String sessionId) {
        return ResponseEntity.ok(dataAccess.get(sessionId));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Hide columns or sheets from the AI",
            description = "Replaces the whole list. Applies from the next question; earlier answers are no longer shown to the model.")
    @ApiResponse(responseCode = "400", description = "A hidden sheet or column is not in the document.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PutMapping("/{sessionId}/access")
    public ResponseEntity<DataAccessDto> changeAccess(@PathVariable String sessionId,
                                                      @RequestBody @Valid DataAccessRequest request) {
        return ResponseEntity.ok(dataAccess.update(sessionId, request));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Check the document's formulas",
            description = "Every formula with what it reads and what reads it, and what looks wrong: errors, lost references, typed numbers, cells unlike their column, ranges that stop short. No model is called.")
    @GetMapping("/{sessionId}/formulas")
    public ResponseEntity<FormulaAudit.Result> formulas(@PathVariable String sessionId) {
        return ResponseEntity.ok(formulas.audit(sessionId));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Explain one formula in words",
            description = "The model is given the formula and the column titles, and no values.")
    @ApiResponse(responseCode = "402", description = "The spend limit for this account is used up.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PostMapping("/{sessionId}/formulas/explain")
    public ResponseEntity<Map<String, String>> explainFormula(@PathVariable String sessionId,
                                                              @RequestBody @Valid ExplainFormulaRequest request) {
        return ResponseEntity.ok(Map.of("explanation", formulas.explain(sessionId, request.sheet(), request.cell())));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Download the current working copy")
    @ApiResponse(responseCode = "404", description = "No such session, or its working copy is gone.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @GetMapping("/{sessionId}/file")
    public ResponseEntity<Resource> file(@PathVariable String sessionId) {
        Resource resource = sessionService.currentFile(sessionId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(XLSX_MIME));
        headers.setContentDisposition(ContentDisposition.inline().filename(resource.getFilename()).build());
        return ResponseEntity.ok().headers(headers).body(resource);
    }

    /** Cells the user typed in the grid, committed as one revision so they survive a refresh. */
    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Commit cells typed in the grid",
            description = "One revision for the batch, so hand edits survive a refresh and can be undone like any other change.")
    @ApiResponse(responseCode = "404", description = "No such session, or it has expired.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PostMapping("/{sessionId}/edits")
    public ResponseEntity<Map<String, Integer>> edits(@PathVariable String sessionId,
                                                      @RequestBody @Valid CellEditsRequest request) {
        return ResponseEntity.ok(Map.of("revision", manualEditService.apply(sessionId, request)));
    }

    @PreAuthorize("@access.maySeeSession(#sessionId)")
    @Operation(summary = "Go back to an earlier revision")
    @ApiResponse(responseCode = "404", description = "No such session, or no such revision in its chain.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @PostMapping("/{sessionId}/revert")
    public ResponseEntity<Map<String, Integer>> revert(@PathVariable String sessionId,
                                                       @RequestBody @Valid RevertRequest request) throws IOException {
        int revision = sessionService.revert(sessionId, request.revision());
        return ResponseEntity.ok(Map.of("revision", revision));
    }

    @PreAuthorize("@authz.superadmin()")
    @Operation(summary = "Delete the session and its revisions")
    @DeleteMapping("/{sessionId}")
    public ResponseEntity<Void> delete(@PathVariable String sessionId) {
        sessionService.delete(sessionId);
        return ResponseEntity.noContent().build();
    }
}
