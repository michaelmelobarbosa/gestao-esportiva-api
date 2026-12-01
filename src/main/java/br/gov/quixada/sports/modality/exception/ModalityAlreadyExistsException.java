package br.gov.quixada.sports.modality.exception;

public class ModalityAlreadyExistsException extends RuntimeException {
    public ModalityAlreadyExistsException(String message) {
        super(message);
    }
}
