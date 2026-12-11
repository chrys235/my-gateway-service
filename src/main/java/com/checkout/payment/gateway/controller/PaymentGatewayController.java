package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.exception.BankException;
import com.checkout.payment.gateway.exception.DuplicatePaymentException;
import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.service.PaymentGatewayService;
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController("api")
public class PaymentGatewayController {

  private final PaymentGatewayService paymentGatewayService;

  public PaymentGatewayController(PaymentGatewayService paymentGatewayService) {
    this.paymentGatewayService = paymentGatewayService;
  }

  @GetMapping("/payment/{id}")
  public ResponseEntity<PaymentResponse> getPostPaymentEventById(@PathVariable UUID id)
      throws PaymentNotFoundException {
    return new ResponseEntity<>(paymentGatewayService.getPaymentById(id), HttpStatus.OK);
  }

  @PostMapping("/payment")
  public ResponseEntity<PaymentResponse> createPayment(
      @Valid @RequestBody PostPaymentRequest request,
      @RequestHeader(value = "Idempotency-Key") String idempotencyKey)
      throws BankException, InvalidPaymentRequestException, DuplicatePaymentException {
    PaymentResponse response = paymentGatewayService.processPayment(request, idempotencyKey);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }
}
