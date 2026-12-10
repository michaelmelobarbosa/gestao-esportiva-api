package br.gov.quixada.sports.stage.exception;

public class StageNotFoundException extends RuntimeException {

    public StageNotFoundException(String message) {
        super(message);
    }
}
