package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.stage.dto.CategoryFormatConfigureRequest;
import br.gov.quixada.sports.stage.dto.CategoryFormatResponse;
import br.gov.quixada.sports.stage.dto.FormatSuggestionItem;
import br.gov.quixada.sports.stage.dto.FormatSuggestionsResponse;
import br.gov.quixada.sports.stage.dto.StageResponse;
import br.gov.quixada.sports.stage.exception.InvalidStageConfigurationException;
import br.gov.quixada.sports.stage.exception.StageAlreadyConfiguredException;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@DisplayName("CategoryFormatController")
class CategoryFormatControllerTest {

    @Mock
    private FormatSuggestionService suggestionService;

    @Mock
    private StageService stageService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        var controller = new CategoryFormatController(suggestionService, stageService);
        mockMvc = ControllerTestSupport.mockMvcValidated(controller);
    }

    @Test
    @DisplayName("GET /format-suggestions should return 200 with ranked suggestions")
    void shouldReturnSuggestions() throws Exception {
        var item = new FormatSuggestionItem(
                FormatPreset.GROUPS_AND_PLAYOFFS,
                true,
                "2 Groups + 4-Team Playoffs",
                "2 balanced groups",
                15,
                5,
                StageConfig.groupStage(false, 2, 2, 0, 4, "CROSS_GROUP_CLASSIC")
        );
        when(suggestionService.suggest(1L, 10L))
                .thenReturn(new FormatSuggestionsResponse(1L, 10L, 8, List.of(item)));

        mockMvc.perform(get("/v1/competitions/1/categories/10/format-suggestions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedTeams").value(8))
                .andExpect(jsonPath("$.suggestions[0].preset").value("GROUPS_AND_PLAYOFFS"))
                .andExpect(jsonPath("$.suggestions[0].recommended").value(true));
    }

    @Test
    @DisplayName("POST /format should return 201 with configured stages")
    void shouldConfigureFormat() throws Exception {
        var stages = List.of(
                new StageResponse(1L, 1, "Group Stage", StageType.GROUP_STAGE,
                        FormatPreset.GROUPS_AND_PLAYOFFS, StageStatus.DRAFT,
                        StageConfig.groupStage(false, 2, 2, 0, 4, "CROSS_GROUP_CLASSIC"), null),
                new StageResponse(2L, 2, "Playoffs", StageType.KNOCKOUT,
                        FormatPreset.GROUPS_AND_PLAYOFFS, StageStatus.DRAFT,
                        StageConfig.knockout(4, true), null)
        );
        when(stageService.configureFormat(eq(1L), eq(10L), any(CategoryFormatConfigureRequest.class)))
                .thenReturn(new CategoryFormatResponse(1L, 10L, FormatPreset.GROUPS_AND_PLAYOFFS, stages));

        mockMvc.perform(post("/v1/competitions/1/categories/10/format")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "preset": "GROUPS_AND_PLAYOFFS",
                                  "groupCount": 2,
                                  "qualifiersPerGroup": 2,
                                  "playoffSize": 4,
                                  "thirdPlaceMatch": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.preset").value("GROUPS_AND_PLAYOFFS"))
                .andExpect(jsonPath("$.stages.length()").value(2));
    }

    @Test
    @DisplayName("POST /format should return 400 when preset is missing and 409 when already configured")
    void shouldValidateAndMapFormatErrors() throws Exception {
        mockMvc.perform(post("/v1/competitions/1/categories/10/format")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("preset"));

        verifyNoInteractions(stageService);

        when(stageService.configureFormat(eq(1L), eq(10L), any()))
                .thenThrow(new StageAlreadyConfiguredException("Format or active matches already exist"));

        mockMvc.perform(post("/v1/competitions/1/categories/10/format")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preset\":\"KNOCKOUT_CUP\"}"))
                .andExpect(status().isConflict());

        when(stageService.configureFormat(eq(1L), eq(10L), any()))
                .thenThrow(new InvalidStageConfigurationException("Knockout cup requires power of 2"));

        mockMvc.perform(post("/v1/competitions/1/categories/10/format")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preset\":\"KNOCKOUT_CUP\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /stages should return configured stages")
    void shouldListStages() throws Exception {
        when(stageService.listStages(1L, 10L)).thenReturn(List.of(
                new StageResponse(1L, 1, "Knockout Cup", StageType.KNOCKOUT,
                        FormatPreset.KNOCKOUT_CUP, StageStatus.IN_PROGRESS,
                        StageConfig.knockout(8, false), null)
        ));

        mockMvc.perform(get("/v1/competitions/1/categories/10/stages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].type").value("KNOCKOUT"));
    }
}
