package com.checkout.payment.gateway.validation;

import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import org.springframework.stereotype.Component;
import java.time.YearMonth;

@Component
public class PaymentRequestValidator {

  public void validateBusinessRules(PostPaymentRequest request)
      throws InvalidPaymentRequestException {
    validateCardNotExpired(request.getExpiryMonth(), request.getExpiryYear());
  }

  // Notes: Cards are valid through the end of their expiry month
  private void validateCardNotExpired(Integer expiryMonth, Integer expiryYear)
      throws InvalidPaymentRequestException {
    YearMonth expiry = YearMonth.of(expiryYear, expiryMonth);

    if (expiry.isBefore(YearMonth.now())) {
      throw new InvalidPaymentRequestException("The card has expired");
    }
  }

  public void validateIdempotencyKey(String idempotencyKey) throws InvalidPaymentRequestException {
    if (idempotencyKey.isBlank()) {
      throw new InvalidPaymentRequestException("Idempotency-Key header must not be blank");
    }
  }
}
