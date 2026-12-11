package com.checkout.payment.gateway.exception;

public class DuplicatePaymentException extends Exception {

  public DuplicatePaymentException(String message) {
    super(message);
  }

}
