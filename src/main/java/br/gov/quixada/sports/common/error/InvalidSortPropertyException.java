package br.gov.quixada.sports.common.error;

public class InvalidSortPropertyException extends RuntimeException {
    public InvalidSortPropertyException(String message) {
        super(message);
    }
}