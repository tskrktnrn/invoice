package sa.datamine.invoice.controller;

import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;

import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.NotFoundException;

/**
 * The messages that no controller catches (CONVENTIONS.md, "Messages"): an error page that gives the reason, never
 * a technical message. Any other exception is a bug and gets the generic 500 page of Spring Boot (error/500.html).
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    /** The record of the page does not exist: 404 page with the reason. */
    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String notFound(NotFoundException exception, Model model) {
        model.addAttribute("reason", exception.getMessage());
        return "error/404";
    }

    /** A refusal that no screen shows: 400 page with the reason. */
    @ExceptionHandler(BusinessException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String refused(BusinessException exception, Model model) {
        model.addAttribute("reason", exception.getMessage());
        return "error/400";
    }
}
