package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchMapper;
import br.gov.quixada.sports.match.dto.MatchScheduleGenerateResponse;
import br.gov.quixada.sports.match.dto.MatchSummaryResponse;
import br.gov.quixada.sports.stage.dto.BracketResponse;
import br.gov.quixada.sports.stage.dto.BracketUpdateRequest;
import br.gov.quixada.sports.stage.dto.StageDetailResponse;
import br.gov.quixada.sports.stage.dto.StageGroupResponse;
import br.gov.quixada.sports.stage.dto.StageGroupsUpdateRequest;
import br.gov.quixada.sports.stage.dto.StageMatchGenerateRequest;
import br.gov.quixada.sports.stage.dto.StageStandingsResponse;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(path = "/v{version}/stages", version = "1.0")
@RequiredArgsConstructor
@Validated
@Tag(name = "Stages", description = "Stage groups, schedule generation, standings, and knockout brackets")
public class StageController {

    private final StageService stageService;
    private final MatchMapper matchMapper;

    @Operation(summary = "Get stage details including groups when applicable")
    @GetMapping("/{stageId}")
    public ResponseEntity<StageDetailResponse> getStage(@PathVariable @Positive Long stageId) {
        return ResponseEntity.ok(stageService.getStageDetail(stageId));
    }

    @Operation(summary = "Automatically draw approved teams into balanced groups")
    @PostMapping("/{stageId}/groups/draw")
    public ResponseEntity<List<StageGroupResponse>> drawGroups(@PathVariable @Positive Long stageId) {
        return ResponseEntity.ok(stageService.drawGroups(stageId));
    }

    @Operation(summary = "Manually update group team assignments before generating matches")
    @PutMapping("/{stageId}/groups")
    public ResponseEntity<List<StageGroupResponse>> updateGroups(
            @PathVariable @Positive Long stageId,
            @RequestBody @Valid StageGroupsUpdateRequest request) {
        return ResponseEntity.ok(stageService.updateGroups(stageId, request));
    }

    @Operation(summary = "Generate or schedule matches for a stage")
    @PostMapping("/{stageId}/matches/generate")
    public ResponseEntity<MatchScheduleGenerateResponse> generateStageMatches(
            @PathVariable @Positive Long stageId,
            @RequestBody(required = false) @Valid StageMatchGenerateRequest request) {
        List<Match> generated = stageService.generateStageMatches(stageId, request);
        int totalRounds = generated.stream().mapToInt(Match::getRound).max().orElse(0);
        List<MatchSummaryResponse> summaries = generated.stream().map(matchMapper::toSummary).toList();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new MatchScheduleGenerateResponse(totalRounds, summaries.size(), summaries));
    }

    @Operation(summary = "Get standings for a group stage or round-robin stage")
    @GetMapping("/{stageId}/standings")
    public ResponseEntity<StageStandingsResponse> getStandings(@PathVariable @Positive Long stageId) {
        return ResponseEntity.ok(stageService.getStageStandings(stageId));
    }

    @Operation(summary = "Get knockout bracket tree for a knockout stage")
    @GetMapping("/{stageId}/bracket")
    public ResponseEntity<BracketResponse> getBracket(@PathVariable @Positive Long stageId) {
        return ResponseEntity.ok(stageService.getBracket(stageId));
    }

    @Operation(summary = "Manually adjust Round 1 pairings of a knockout bracket before matches start")
    @PutMapping("/{stageId}/bracket")
    public ResponseEntity<BracketResponse> updateBracket(
            @PathVariable @Positive Long stageId,
            @RequestBody @Valid BracketUpdateRequest request) {
        return ResponseEntity.ok(stageService.updateBracket(stageId, request));
    }
}
