package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.stage.dto.CategoryFormatConfigureRequest;
import br.gov.quixada.sports.stage.dto.CategoryFormatResponse;
import br.gov.quixada.sports.stage.dto.FormatSuggestionsResponse;
import br.gov.quixada.sports.stage.dto.StageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(
        path = "/v{version}/competitions/{competitionId}/categories/{categoryId}",
        version = "1.0")
@RequiredArgsConstructor
@Validated
@Tag(name = "Category Formats", description = "Competition format suggestions, configuration, and stages")
public class CategoryFormatController {

    private final FormatSuggestionService suggestionService;
    private final StageService stageService;

    @Operation(summary = "Suggest competition formats based on approved team count")
    @GetMapping("/format-suggestions")
    public ResponseEntity<FormatSuggestionsResponse> suggestFormats(
            @PathVariable @Positive Long competitionId,
            @PathVariable @Positive Long categoryId) {
        return ResponseEntity.ok(suggestionService.suggest(competitionId, categoryId));
    }

    @Operation(summary = "Configure competition format and stages for a category")
    @PostMapping("/format")
    public ResponseEntity<CategoryFormatResponse> configureFormat(
            @PathVariable @Positive Long competitionId,
            @PathVariable @Positive Long categoryId,
            @RequestBody @Valid CategoryFormatConfigureRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(stageService.configureFormat(competitionId, categoryId, request));
    }

    @Operation(summary = "List stages configured for a competition category")
    @GetMapping("/stages")
    public ResponseEntity<List<StageResponse>> listStages(
            @PathVariable @Positive Long competitionId,
            @PathVariable @Positive Long categoryId) {
        return ResponseEntity.ok(stageService.listStages(competitionId, categoryId));
    }
}
