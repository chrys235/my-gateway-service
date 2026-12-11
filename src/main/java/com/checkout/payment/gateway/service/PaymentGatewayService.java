package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.bank.BankClient;
import com.checkout.payment.gateway.bank.BankPaymentResponse;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.BankException;
import com.checkout.payment.gateway.exception.DuplicatePaymentException;
import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.IdempotencyRepository;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import java.util.UUID;
import com.checkout.payment.gateway.validation.PaymentRequestValidator;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentGatewayService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentGatewayService.class);

  private final PaymentsRepository paymentsRepository;
  private final IdempotencyRepository idempotencyRepository;
  private final PaymentRequestValidator paymentRequestValidator;
  private final BankClient bankClient;
  private final MeterRegistry meterRegistry;

  public PaymentGatewayService(
      PaymentsRepository paymentsRepository,
      IdempotencyRepository idempotencyRepository,
      PaymentRequestValidator paymentRequestValidator,
      BankClient bankClient,
      MeterRegistry meterRegistry) {
    this.paymentsRepository = paymentsRepository;
    this.idempotencyRepository = idempotencyRepository;
    this.paymentRequestValidator = paymentRequestValidator;
    this.bankClient = bankClient;
    this.meterRegistry = meterRegistry;
  }

  public PaymentResponse getPaymentById(UUID id) throws PaymentNotFoundException {
    LOG.debug("Requesting access to to payment with ID {}", id);
    return paymentsRepository.get(id).orElseThrow(() -> new PaymentNotFoundException("Invalid ID"));
  }

  public PaymentResponse processPayment(PostPaymentRequest request, String idempotencyKey)
      throws BankException, InvalidPaymentRequestException, DuplicatePaymentException {

    // validations
    paymentRequestValidator.validateIdempotencyKey(idempotencyKey);
    paymentRequestValidator.validateBusinessRules(request);

    UUID paymentId = UUID.randomUUID();
    UUID existingPaymentId = idempotencyRepository.addKey(idempotencyKey, paymentId);
    if (existingPaymentId != null) {
      throw new DuplicatePaymentException(duplicateMessage(existingPaymentId));
    }

    try {
      return authorizeAndSave(paymentId, request);
    } catch (Exception e) {
      idempotencyRepository.invalidateKey(idempotencyKey);
      throw e;
    }
  }

  private PaymentResponse authorizeAndSave(UUID paymentId, PostPaymentRequest request)
      throws BankException {
    BankPaymentResponse bankResponse = bankClient.authorize(request);
    PaymentStatus status =
        bankResponse.authorized() ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED;

    PaymentResponse payment = new PaymentResponse(
        paymentId,
        status,
        extractLastFour(request.getCardNumber()),
        request.getExpiryMonth(),
        request.getExpiryYear(),
        request.getCurrency(),
        request.getAmount());

    paymentsRepository.add(payment);
    meterRegistry.counter("payments.processed", "status", status.name()).increment();
    LOG.info("Payment {} processed with status {}", payment.id(), payment.status());
    return payment;
  }

  private String duplicateMessage(UUID existingPaymentId) {
    if (paymentsRepository.get(existingPaymentId).isPresent()) {
      return "Payment " + existingPaymentId + " was already processed for this Idempotency-Key";
    }
    return "Payment " + existingPaymentId + " for this Idempotency-Key is still in progress";
  }

  private String extractLastFour(String cardNumber) {
    return cardNumber.substring(cardNumber.length() - 4);
  }
}
