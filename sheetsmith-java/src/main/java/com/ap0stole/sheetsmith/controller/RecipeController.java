package com.ap0stole.sheetsmith.controller;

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
    @Operation(summary = "Delete a recipe")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        recipes.delete(id);
        return ResponseEntity.noContent().build();
    }
}
