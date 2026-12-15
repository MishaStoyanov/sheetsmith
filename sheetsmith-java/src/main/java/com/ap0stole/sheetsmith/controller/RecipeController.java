package com.ap0stole.sheetsmith.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import com.ap0stole.sheetsmith.domain.dto.ApplyRecipeRequest;
import com.ap0stole.sheetsmith.domain.dto.PlanResponseDto;
import com.ap0stole.sheetsmith.domain.dto.RecipeDto;
import com.ap0stole.sheetsmith.domain.dto.SaveRecipeRequest;
import com.ap0stole.sheetsmith.services.recipe.RecipeService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Approved plans, kept to be applied again to a file of the same kind. */
@RestController
@RequestMapping("/api/recipes")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipes;

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "List your recipes")
    @GetMapping
    public List<RecipeDto> list() {
        return recipes.list();
    }

    @PreAuthorize("@access.maySeeSession(#request.sessionId())")
    @Operation(summary = "Save a plan as a recipe",
            description = "The steps are kept with the column titles of the session's current revision.")
    @PostMapping
    public RecipeDto save(@RequestBody @Valid SaveRecipeRequest request) {
        return recipes.save(request);
    }

    @PreAuthorize("@access.maySeeSession(#request.sessionId())")
    @Operation(summary = "Plan a recipe against a document",
            description = "Moves the steps to this document's columns and rows. No model is called; "
                    + "the answer is a plan to review and apply like any other. 409 when the file does not fit.")
    @PostMapping("/{id}/plan")
    public PlanResponseDto plan(@PathVariable Long id, @RequestBody @Valid ApplyRecipeRequest request) {
        return recipes.plan(id, request.sessionId());
    }

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "Run a recipe on a file",
            description = "One call for a script or a workflow: upload, apply, get the file back. No model is called. X-SheetSmith-Status says PARTIAL when some steps failed, and X-SheetSmith-Failed how many. 409 when the file does not fit or nothing could be applied.")
    @PostMapping(value = "/{id}/run", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Resource> run(@PathVariable Long id, @RequestParam("file") MultipartFile file) throws IOException {
        RecipeService.Run run = recipes.run(id, file);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header("X-SheetSmith-Status", run.status())
                .header("X-SheetSmith-Failed", String.valueOf(run.failed()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(run.filename(), StandardCharsets.UTF_8).build().toString())
                .body(run.file());
    }

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "Delete a recipe")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        recipes.delete(id);
        return ResponseEntity.noContent().build();
    }
}
