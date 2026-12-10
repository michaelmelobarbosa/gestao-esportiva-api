package br.gov.quixada.sports.stage.exception;

public class InvalidStageConfigurationException extends RuntimeException {

    public InvalidStageConfigurationException(String message) {
        super(message);
    }

    public InvalidStageConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
