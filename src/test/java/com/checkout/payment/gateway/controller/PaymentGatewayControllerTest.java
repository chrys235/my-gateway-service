package com.checkout.payment.gateway.controller;


import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.bank.BankClient;
import com.checkout.payment.gateway.bank.BankPaymentResponse;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.BankBadResponseException;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import java.time.YearMonth;
import java.util.UUID;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentGatewayControllerTest {

  @Autowired
  private MockMvc mvc;
  @Autowired
  PaymentsRepository paymentsRepository;
  @MockBean
  private BankClient bankClient;

  @Test
  void whenPaymentWithIdExistThenCorrectPaymentIsReturned() throws Exception {
    PaymentResponse payment = new PaymentResponse(
        UUID.randomUUID(),
        PaymentStatus.AUTHORIZED,
        "4321",
        12,
        2024,
        "USD",
        10);

    paymentsRepository.add(payment);

    mvc.perform(MockMvcRequestBuilders.get("/payment/" + payment.id()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(payment.status().getName()))
        .andExpect(jsonPath("$.card_number_last_four").value(payment.cardNumberLastFour()))
        .andExpect(jsonPath("$.expiry_month").value(payment.expiryMonth()))
        .andExpect(jsonPath("$.expiry_year").value(payment.expiryYear()))
        .andExpect(jsonPath("$.currency").value(payment.currency()))
        .andExpect(jsonPath("$.amount").value(payment.amount()));
  }

  @Test
  void whenPaymentWithIdDoesNotExistThen404IsReturned() throws Exception {
    mvc.perform(MockMvcRequestBuilders.get("/payment/" + UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Page not found"));
  }

  @Test
  void whenValidPaymentThen201WithAuthorizedPayment() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-code"));

    mvc.perform(postPayment(validBody(), newKey()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").exists())
        .andExpect(jsonPath("$.status").value(PaymentStatus.AUTHORIZED.getName()))
        .andExpect(jsonPath("$.card_number_last_four").value("8877"))
        .andExpect(jsonPath("$.card_number").doesNotExist());
  }

  @Test
  void whenBankDeclinesThen201WithDeclinedPayment() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(false, ""));

    mvc.perform(postPayment(validBody(), newKey()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value(PaymentStatus.DECLINED.getName()));
  }

  @Test
  void whenCardNumberInvalidThen400Rejected() throws Exception {
    String body = validBody().replace("2222405343248877", "123");

    mvc.perform(postPayment(body, newKey()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(PaymentStatus.REJECTED.getName()))
        .andExpect(jsonPath("$.message").value("Card number must contain 14 to 19 digits"));
  }

  @Test
  void whenAmountIsDecimalThen400Rejected() throws Exception {
    String body = validBody().replace("\"amount\": 100", "\"amount\": 10.50");

    mvc.perform(postPayment(body, newKey()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("malformed request body"));
  }

  @Test
  void whenIdempotencyKeyMissingThen400() throws Exception {
    mvc.perform(post("/payment").contentType(MediaType.APPLICATION_JSON).content(validBody()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Idempotency-Key header is required"));
  }

  @Test
  void whenSameIdempotencyKeyReusedThen409() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-code"));
    String key = newKey();

    mvc.perform(postPayment(validBody(), key)).andExpect(status().isCreated());
    mvc.perform(postPayment(validBody(), key)).andExpect(status().isConflict());
  }

  @Test
  void whenBankUnavailableThen503() throws Exception {
    when(bankClient.authorize(any())).thenThrow(new BankUnavailableException("down"));

    mvc.perform(postPayment(validBody(), newKey()))
        .andExpect(status().isServiceUnavailable());
  }

  @Test
  void whenBankTimesOutThen504() throws Exception {
    when(bankClient.authorize(any())).thenThrow(new BankTimeoutException("timeout"));

    mvc.perform(postPayment(validBody(), newKey()))
        .andExpect(status().isGatewayTimeout());
  }

  @Test
  void whenBankResponseInvalidThen502() throws Exception {
    when(bankClient.authorize(any())).thenThrow(new BankBadResponseException("bad"));

    mvc.perform(postPayment(validBody(), newKey()))
        .andExpect(status().isBadGateway());
  }

  private MockHttpServletRequestBuilder postPayment(String body, String idempotencyKey) {
    return post("/payment")
        .contentType(MediaType.APPLICATION_JSON)
        .header("Idempotency-Key", idempotencyKey)
        .content(body);
  }

  private String newKey() {
    return UUID.randomUUID().toString();
  }

  private String validBody() {
    YearMonth nextMonth = YearMonth.now().plusMonths(1);
    return """
        {
              "card_number": "2222405343248877",
              "expiry_month": %d,
              "expiry_year": %d,
              "currency": "GBP",
              "amount": 100,
              "cvv": "123"
        }
        """.formatted(nextMonth.getMonthValue(), nextMonth.getYear());
  }
}

