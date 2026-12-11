package com.checkout.payment.gateway.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class PaymentRequestValidatorTest {

  private final PaymentRequestValidator validator = new PaymentRequestValidator();

  @Test
  void acceptsCardExpiringThisMonth() {
    PostPaymentRequest request = requestExpiring(YearMonth.now());
    assertDoesNotThrow(() -> validator.validateBusinessRules(request));
  }

  @Test
  void acceptsCardExpiringInFuture() {
    PostPaymentRequest request = requestExpiring(YearMonth.now().plusMonths(1));
    assertDoesNotThrow(() -> validator.validateBusinessRules(request));
  }

  @Test
  void rejectsCardExpiredLastMonth() {
    PostPaymentRequest request = requestExpiring(YearMonth.now().minusMonths(1));
    assertThrows(InvalidPaymentRequestException.class,
        () -> validator.validateBusinessRules(request));
  }

  @Test
  void rejectsBlankIdempotencyKey() {
    assertThrows(InvalidPaymentRequestException.class,
        () -> validator.validateIdempotencyKey("  "));
  }

  @Test
  void acceptsNonBlankIdempotencyKey() {
    assertDoesNotThrow(() -> validator.validateIdempotencyKey("key-1"));
  }

  private PostPaymentRequest requestExpiring(YearMonth expiry) {
    PostPaymentRequest request = new PostPaymentRequest();
    request.setCardNumber("2222405343248877");
    request.setExpiryMonth(expiry.getMonthValue());
    request.setExpiryYear(expiry.getYear());
    request.setCurrency("GBP");
    request.setAmount(100);
    request.setCvv("123");
    return request;
  }
}
