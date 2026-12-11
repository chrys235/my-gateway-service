package com.checkout.payment.gateway.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.bank.BankClient;
import com.checkout.payment.gateway.bank.BankPaymentResponse;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.exception.DuplicatePaymentException;
import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.repository.IdempotencyRepository;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import com.checkout.payment.gateway.validation.PaymentRequestValidator;
import java.time.YearMonth;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentGatewayServiceTest {

  private BankClient bankClient;
  private PaymentGatewayService service;

  @BeforeEach
  void setUp() {
    bankClient = mock(BankClient.class);
    SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    service = new PaymentGatewayService(
        new PaymentsRepository(),
        new IdempotencyRepository(30, 1000),
        new PaymentRequestValidator(),
        bankClient,
        meterRegistry);
  }

  @Test
  void authorizedPaymentIsStoredWithLastFourDigitsOnly() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-code"));

    PaymentResponse response = service.processPayment(validRequest(), "key-1");

    assertEquals(PaymentStatus.AUTHORIZED, response.status());
    assertEquals("8877", response.cardNumberLastFour());
    assertEquals(response.id(), service.getPaymentById(response.id()).id());
  }

  @Test
  void declinedPaymentIsStored() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(false, ""));

    PaymentResponse response = service.processPayment(validRequest(), "key-1");

    assertEquals(PaymentStatus.DECLINED, response.status());
    assertEquals(response.id(), service.getPaymentById(response.id()).id());
  }

  @Test
  void sameIdempotencyKeyIsRejectedAndBankCalledOnce() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-code"));
    service.processPayment(validRequest(), "key-1");

    assertThrows(DuplicatePaymentException.class,
        () -> service.processPayment(validRequest(), "key-1"));
    verify(bankClient, times(1)).authorize(any());
  }

  @Test
  void keyIsReleasedWhenBankFailsSoRetrySucceeds() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankUnavailableException("down"))
        .thenReturn(new BankPaymentResponse(true, "auth-code"));

    assertThrows(BankUnavailableException.class,
        () -> service.processPayment(validRequest(), "key-1"));
    PaymentResponse retry = service.processPayment(validRequest(), "key-1");

    assertEquals(PaymentStatus.AUTHORIZED, retry.status());
    verify(bankClient, times(2)).authorize(any());
  }

  @Test
  void expiredCardIsRejectedWithoutCallingBank() throws Exception {
    PostPaymentRequest request = validRequest();
    YearMonth lastMonth = YearMonth.now().minusMonths(1);
    request.setExpiryMonth(lastMonth.getMonthValue());
    request.setExpiryYear(lastMonth.getYear());

    assertThrows(InvalidPaymentRequestException.class,
        () -> service.processPayment(request, "key-1"));
    verify(bankClient, never()).authorize(any());
  }

  @Test
  void unknownPaymentIdThrowsNotFound() {
    assertThrows(PaymentNotFoundException.class,
        () -> service.getPaymentById(UUID.randomUUID()));
  }

  private PostPaymentRequest validRequest() {
    YearMonth nextMonth = YearMonth.now().plusMonths(1);
    PostPaymentRequest request = new PostPaymentRequest();
    request.setCardNumber("2222405343248877");
    request.setExpiryMonth(nextMonth.getMonthValue());
    request.setExpiryYear(nextMonth.getYear());
    request.setCurrency("GBP");
    request.setAmount(100);
    request.setCvv("123");
    return request;
  }

  @Test
  void secondRequestWhileFirstInFlightIsRejectedAndBankCalledOnce() throws Exception {
    CountDownLatch bankCalled = new CountDownLatch(1);
    CountDownLatch releaseBank = new CountDownLatch(1);

    when(bankClient.authorize(any())).thenAnswer(invocation -> {
      bankCalled.countDown();
      releaseBank.await(5, TimeUnit.SECONDS);
      return new BankPaymentResponse(true, "auth-code");
    });

    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<PaymentResponse> first = executor.submit(
          () -> service.processPayment(validRequest(), "key-1"));
      assertTrue(bankCalled.await(5, TimeUnit.SECONDS));

      DuplicatePaymentException duplicate = assertThrows(DuplicatePaymentException.class,
          () -> service.processPayment(validRequest(), "key-1"));
      assertTrue(duplicate.getMessage().contains("still in progress"));

      releaseBank.countDown();
      assertEquals(PaymentStatus.AUTHORIZED, first.get(5, TimeUnit.SECONDS).status());
      verify(bankClient, times(1)).authorize(any());

    } finally {
      executor.shutdownNow();
    }
  }
}
