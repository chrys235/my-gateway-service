package com.checkout.payment.gateway.exception;

public class PaymentNotFoundException extends Exception{
  public PaymentNotFoundException(String message) {
    super(message);
  }
}
