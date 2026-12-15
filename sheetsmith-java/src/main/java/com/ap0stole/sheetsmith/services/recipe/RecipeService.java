package com.ap0stole.sheetsmith.services.recipe;

import com.ap0stole.sheetsmith.auth.CurrentUser;
import com.ap0stole.sheetsmith.domain.dto.PlanResponseDto;
import com.ap0stole.sheetsmith.domain.dto.PlanStepDto;
import com.ap0stole.sheetsmith.domain.dto.RecipeDto;
import com.ap0stole.sheetsmith.domain.dto.SaveRecipeRequest;
import com.ap0stole.sheetsmith.domain.entity.DocumentSession;
import com.ap0stole.sheetsmith.domain.entity.Recipe;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.repository.RecipeRepository;
import com.ap0stole.sheetsmith.services.DocumentSessionService;
import com.ap0stole.sheetsmith.services.JobService;
import com.ap0stole.sheetsmith.services.excel.ActionRegistry;
import com.ap0stole.sheetsmith.services.excel.StepTense;
import lombok.RequiredArgsConstructor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Keeps approved plans and replays them on other files. Replaying calls no model: the steps are
 * moved to the new file's columns and rows and handed back as a plan to review.
 */
@Service
@RequiredArgsConstructor
public class RecipeService {

    private final RecipeRepository recipes;
    private final DocumentSessionService sessions;
    private final JobService jobs;
    private final ActionRegistry actions;
    private final CurrentUser currentUser;
    private final Clock clock;

    private final JsonMapper mapper = JsonMapper.builder().build();

    public RecipeDto save(SaveRecipeRequest request) {
        List<SheetShape> shapes = shapesOf(sessions.require(request.sessionId()));
        Recipe saved = recipes.save(new Recipe(null, owner(), request.name().strip(),
                mapper.writeValueAsString(request.steps()), mapper.writeValueAsString(shapes),
                LocalDateTime.now(clock)));
        return dto(saved);
    }

    public List<RecipeDto> list() {
        return recipes.findByOwnerIdOrderByCreatedAtDesc(owner()).stream().map(this::dto).toList();
    }

    public void delete(Long id) {
        recipes.delete(own(id));
    }

    public PlanResponseDto plan(Long id, String sessionId) {
        Recipe recipe = own(id);
        DocumentSession session = sessions.require(sessionId);
        List<SheetShape> before = mapper.readValue(recipe.getShapes(), new TypeReference<>() {
        });
        List<PlanStepDto> moved;
        try {
            moved = new RecipeRemapper(before, shapesOf(session)).remap(steps(recipe));
        } catch (RecipeRemapper.DoesNotFit e) {
            throw new ApiException(ErrorCode.RECIPE_DOES_NOT_FIT, e.getMessage());
        }
        return jobs.planFromSteps(session, "Recipe: " + recipe.getName(), moved);
    }

    private List<PlanStepDto> steps(Recipe recipe) {
        return mapper.readValue(recipe.getSteps(), new TypeReference<>() {
        });
    }

    private RecipeDto dto(Recipe recipe) {
        List<String> described = steps(recipe).stream()
                .map(step -> actions.describe(step.type(), step.properties(), StepTense.IMPERATIVE))
                .toList();
        return new RecipeDto(recipe.getId(), recipe.getName(), described, recipe.getCreatedAt());
    }

    /** Somebody else's recipe is answered like one that does not exist. */
    private Recipe own(Long id) {
        return recipes.findById(id)
                .filter(recipe -> Objects.equals(recipe.getOwnerId(), owner()))
                .orElseThrow(() -> new ApiException(ErrorCode.RECIPE_NOT_FOUND, "No such recipe"));
    }

    private Long owner() {
        return currentUser.id().orElse(null);
    }

    private List<SheetShape> shapesOf(DocumentSession session) {
        try (InputStream in = Files.newInputStream(sessions.currentPath(session));
             XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            return SheetShape.of(workbook);
        } catch (IOException e) {
            throw new ApiException(ErrorCode.PROCESSING_ERROR, "Could not read the document: " + e.getMessage());
        }
    }
}
