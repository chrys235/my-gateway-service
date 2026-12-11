package com.checkout.payment.gateway.exception;

public class BankBadResponseException extends BankException {

  public BankBadResponseException(String message) {
    super(message);
  }
}

