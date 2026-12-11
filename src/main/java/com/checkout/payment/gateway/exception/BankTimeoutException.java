package com.checkout.payment.gateway.exception;

public class BankTimeoutException extends BankException {

  public BankTimeoutException(String message) {
    super(message);
  }
}
