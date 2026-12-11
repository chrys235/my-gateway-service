package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

@ControllerAdvice
public class CommonExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(CommonExceptionHandler.class);

  // error handler for non-existent payment
  @ExceptionHandler(PaymentNotFoundException.class)
  public ResponseEntity<ErrorResponse> handlePaymentNotFound(PaymentNotFoundException ex) {
    LOG.info("Page not found: {}", ex.getMessage());
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("Page not found"));
  }

  // error handler for malformed validations, see PostPaymentRequest annotation validations
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ErrorResponse> handleFieldValidationErrors(
      MethodArgumentNotValidException e) {
    String message = e.getBindingResult().getFieldError().getDefaultMessage();
    LOG.info("Payment rejected: {}", message);
    return ResponseEntity.badRequest().body(new ErrorResponse(PaymentStatus.REJECTED, message));
  }

  // error handler for validation rule errors, see PaymentRequestValidator
  @ExceptionHandler(InvalidPaymentRequestException.class)
  public ResponseEntity<ErrorResponse> handleBusinessRuleViolation(
      InvalidPaymentRequestException e) {
    LOG.info("Payment rejected: {}", e.getMessage());
    return ResponseEntity.badRequest()
        .body(new ErrorResponse(PaymentStatus.REJECTED, e.getMessage()));
  }

  // error handler for malformed requests
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ErrorResponse> handleMalformedBody(HttpMessageNotReadableException e) {
    LOG.info("Payment reject: malformed request body");
    return ResponseEntity.badRequest()
        .body(new ErrorResponse(PaymentStatus.REJECTED, "malformed request body"));
  }

  @ExceptionHandler(BankUnavailableException.class)
  public ResponseEntity<ErrorResponse> handleBankUnavailable(BankUnavailableException e) {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .body(new ErrorResponse("Bank unavailable"));
  }

  @ExceptionHandler(DuplicatePaymentException.class)
  public ResponseEntity<ErrorResponse> handleDuplicatePayment(DuplicatePaymentException e) {
    LOG.info("Duplicate payment request: {}", e.getMessage());
    return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.getMessage()));
  }

  @ExceptionHandler(MissingRequestHeaderException.class)
  public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException e) {
    String message = e.getHeaderName() + " header is required";
    LOG.info("Payment rejected: {}", message);
    return ResponseEntity.badRequest().body(new ErrorResponse(PaymentStatus.REJECTED, message));
  }

  @ExceptionHandler(BankTimeoutException.class)
  public ResponseEntity<ErrorResponse> handleBankTimeout(BankTimeoutException e) {
    return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
        .body(new ErrorResponse("Bank did not respond in time"));
  }


  @ExceptionHandler(BankBadResponseException.class)
  public ResponseEntity<ErrorResponse> handleBankBadResponse(BankBadResponseException e) {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
        .body(new ErrorResponse("Invalid response from bank"));
  }
}
