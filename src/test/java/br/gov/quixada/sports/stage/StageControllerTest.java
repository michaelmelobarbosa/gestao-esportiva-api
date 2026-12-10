package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchMapper;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.dto.MatchSummaryResponse;
import br.gov.quixada.sports.stage.dto.BracketResponse;
import br.gov.quixada.sports.stage.dto.BracketUpdateRequest;
import br.gov.quixada.sports.stage.dto.StageDetailResponse;
import br.gov.quixada.sports.stage.dto.StageGroupResponse;
import br.gov.quixada.sports.stage.dto.StageStandingsResponse;
import br.gov.quixada.sports.stage.exception.StageNotEditableException;
import br.gov.quixada.sports.stage.exception.StageNotFoundException;
import br.gov.quixada.sports.support.ControllerTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@DisplayName("StageController")
class StageControllerTest {

    @Mock
    private StageService stageService;

    @Mock
    private MatchMapper matchMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        var controller = new StageController(stageService, matchMapper);
        mockMvc = ControllerTestSupport.mockMvcValidated(controller);
    }

    @Test
    @DisplayName("GET /v1/stages/{stageId} should return stage details and 404 when missing")
    void shouldGetStageDetail() throws Exception {
        when(stageService.getStageDetail(5L)).thenReturn(new StageDetailResponse(
                5L, 1L, 10L, 1, "Group Stage", StageType.GROUP_STAGE,
                FormatPreset.GROUPS_AND_PLAYOFFS, StageStatus.DRAFT,
                StageConfig.groupStage(false, 2, 2, 0, 4, "CROSS_GROUP_CLASSIC"),
                List.of(new StageGroupResponse(1L, "A", "Group A", 1, List.of()))
        ));

        mockMvc.perform(get("/v1/stages/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.groups[0].code").value("A"));

        when(stageService.getStageDetail(99L)).thenThrow(new StageNotFoundException("Stage not found"));
        mockMvc.perform(get("/v1/stages/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /v1/stages/{stageId}/groups/draw and PUT /groups should update groups")
    void shouldDrawAndUpdateGroups() throws Exception {
        when(stageService.drawGroups(5L)).thenReturn(List.of(
                new StageGroupResponse(1L, "A", "Group A", 1, List.of())
        ));
        mockMvc.perform(post("/v1/stages/5/groups/draw"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("A"));

        mockMvc.perform(put("/v1/stages/5/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groups\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(matchMapper);
    }

    @Test
    @DisplayName("POST /v1/stages/{stageId}/matches/generate should return 201")
    void shouldGenerateStageMatches() throws Exception {
        var match = Match.builder().id(10L).round(1).status(MatchStatus.SCHEDULED).build();
        when(stageService.generateStageMatches(eq(5L), any())).thenReturn(List.of(match));
        when(matchMapper.toSummary(match)).thenReturn(new MatchSummaryResponse(
                10L, 1, null, null, MatchStatus.SCHEDULED, null, null,
                1L, 10L, 101L, "A", 102L, "B",
                5L, 1L, "A", null, false, null, null, null, null
        ));

        mockMvc.perform(post("/v1/stages/5/matches/generate"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalRounds").value(1))
                .andExpect(jsonPath("$.totalMatches").value(1));
    }

    @Test
    @DisplayName("GET /standings, GET /bracket, and PUT /bracket should behave correctly")
    void shouldGetStandingsAndManageBracket() throws Exception {
        when(stageService.getStageStandings(5L))
                .thenReturn(new StageStandingsResponse(5L, StageType.GROUP_STAGE, List.of(), List.of()));
        mockMvc.perform(get("/v1/stages/5/standings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stageType").value("GROUP_STAGE"));

        when(stageService.getBracket(6L)).thenReturn(new BracketResponse(
                6L, StageStatus.IN_PROGRESS, true, null, null, null, List.of()));
        mockMvc.perform(get("/v1/stages/6/bracket"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thirdPlaceMatch").value(true));

        when(stageService.updateBracket(eq(6L), any(BracketUpdateRequest.class)))
                .thenThrow(new StageNotEditableException("Bracket cannot be edited after a knockout match has started"));
        mockMvc.perform(put("/v1/stages/6/bracket")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "matches": [
                                    {"matchId": 1, "homeRegistrationId": 10, "awayRegistrationId": 20}
                                  ]
                                }
                                """))
                .andExpect(status().isConflict());
    }
}
