package com.ap0stole.sheetsmith.controller;

import com.ap0stole.sheetsmith.auth.ApiKeyService;
import com.ap0stole.sheetsmith.domain.dto.ApiKeyDto;
import com.ap0stole.sheetsmith.domain.dto.CreateApiKeyRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

/** Reached by signing in only: a key cannot make or withdraw keys. */
@Tag(name = "API keys", description = "Keys for programs that act for you, such as an MCP client or an n8n workflow. A key opens documents, recipes and comparisons with an ordinary user's rights, whatever its owner's are, and nothing of the settings or accounts.")
@RestController
@RequestMapping("/api/keys")
@RequiredArgsConstructor
public class ApiKeyController {

    private final ApiKeyService keys;

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "List your keys", description = "Their names and first characters. The keys themselves are not kept.")
    @GetMapping
    public List<ApiKeyDto> list() {
        return keys.list();
    }

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "Create a key", description = "The only answer that carries the key.")
    @PostMapping
    public ApiKeyDto create(@RequestBody @Valid CreateApiKeyRequest request) {
        return keys.create(request.name());
    }

    @PreAuthorize("@authz.signedIn()")
    @Operation(summary = "Delete a key", description = "It stops working at once.")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        keys.delete(id);
        return ResponseEntity.noContent().build();
    }
}
