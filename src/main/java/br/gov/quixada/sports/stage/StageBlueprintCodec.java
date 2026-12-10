package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.stage.exception.InvalidStageConfigurationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class StageBlueprintCodec {

    private final ObjectMapper objectMapper;

    public String serialize(StageConfig config) {
        if (config == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(config);
        } catch (RuntimeException ex) {
            throw new InvalidStageConfigurationException("Failed to serialize stage configuration", ex);
        }
    }

    public StageConfig deserialize(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return new StageConfig(null, null, null, null, null, null, null, null);
        }
        try {
            return objectMapper.readValue(configJson, StageConfig.class);
        } catch (RuntimeException ex) {
            throw new InvalidStageConfigurationException("Failed to deserialize stage configuration", ex);
        }
    }
}
