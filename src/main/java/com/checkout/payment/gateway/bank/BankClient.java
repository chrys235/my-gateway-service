package com.checkout.payment.gateway.bank;

import com.checkout.payment.gateway.exception.BankBadResponseException;
import com.checkout.payment.gateway.exception.BankException;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

@Component
public class BankClient {

  private static final Logger LOG = LoggerFactory.getLogger(BankClient.class);

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final URI paymentsUri;
  private final long requestTimeoutMs;
  private final MeterRegistry meterRegistry;

  public BankClient(@Value("${bank.payments.url}") URI paymentsUri,
      @Value("${bank.timeout.connect.ms}") long connectTimeoutMs,
      @Value("${bank.timeout.request.ms}") long requestTimeoutMs,
      MeterRegistry meterRegistry,
      ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
    this.paymentsUri = paymentsUri;
    this.requestTimeoutMs = requestTimeoutMs;
    this.meterRegistry = meterRegistry;
    this.httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofMillis(connectTimeoutMs))
        .build();
  }

  public BankPaymentResponse authorize(PostPaymentRequest request) throws BankException {
    Timer.Sample sample = Timer.start(meterRegistry);
    try {
      return callBank(request);
    } finally {
      sample.stop(Timer.builder("bank.authorize.duration")
          .publishPercentileHistogram()
          .register(meterRegistry));
    }
  }

  private BankPaymentResponse callBank(PostPaymentRequest request)
      throws BankUnavailableException, BankBadResponseException, BankTimeoutException {
    HttpRequest httpRequest = HttpRequest.newBuilder()
        .uri(paymentsUri)
        .timeout(Duration.ofMillis(requestTimeoutMs))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(toJson(toBankRequest(request))))
        .build();

    HttpResponse<String> response = send(httpRequest);
    int status = response.statusCode();

    if (status == 200) {
      return fromJson(response.body());
    }

    if (status >= 500) {
      LOG.error("Bank Unavailable, status {}", status);
      throw new BankUnavailableException("Bank returned status " + status);
    }

    LOG.error("Bank rejected gateway request with status {}", status);
    throw new BankBadResponseException("Bank rejected gateway request with status " + status);
  }

  private HttpResponse<String> send(HttpRequest request)
      throws BankUnavailableException, BankTimeoutException {
    try {
      return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (HttpConnectTimeoutException e) {
      LOG.error("Bank connect timeout");
      throw new BankUnavailableException("Error connecting to the bank");
    } catch (HttpTimeoutException e) {
      LOG.error("Bank request timed out after {} ms", requestTimeoutMs);
      throw new BankTimeoutException("Bank request timed out");
    } catch (IOException e) {
      LOG.error("Bank unreachable: {}", e.getMessage());
      throw new BankUnavailableException("Bank unreachable");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new BankUnavailableException("Interrupted while calling the bank");
    }
  }


  private BankPaymentRequest toBankRequest(PostPaymentRequest request) {
    String expiryDate = String.format("%02d/%d", request.getExpiryMonth(), request.getExpiryYear());
    return new BankPaymentRequest(
        request.getCardNumber(),
        expiryDate,
        request.getCurrency(),
        request.getAmount(),
        request.getCvv()
    );
  }

  private String toJson(BankPaymentRequest bankPaymentRequest) {
    try {
      return objectMapper.writeValueAsString(bankPaymentRequest);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Failed to serialise bank request", e);
    }
  }

  private BankPaymentResponse fromJson(String body)
      throws BankBadResponseException {
    try {
      return objectMapper.readValue(body, BankPaymentResponse.class);
    } catch (JsonProcessingException e) {
      LOG.error("Could not parse the response the bank returned");
      throw new BankBadResponseException("Unreadable bank response");
    }
  }
}
