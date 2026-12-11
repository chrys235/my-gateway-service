package com.checkout.payment.gateway.exception;

public class InvalidPaymentRequestException extends Exception {

  public InvalidPaymentRequestException(String message) {
    super(message);
  }
}