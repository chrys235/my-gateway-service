package com.checkout.payment.gateway.repository;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import java.time.Duration;
import java.util.UUID;

@Repository
public class IdempotencyRepository {

  private final Cache<String, UUID> paymentsIdsByKey;

  public IdempotencyRepository(@Value("${idempotency.ttl.seconds}") long ttlSeconds,
                               @Value("${idempotency.max.keys}") long maxKeys) {
    this.paymentsIdsByKey = Caffeine.newBuilder()
        .expireAfterWrite(Duration.ofSeconds(ttlSeconds))
        .maximumSize(maxKeys)
        .build();
  }

  public UUID addKey(String idepotencyKey, UUID paymentId) {
    return paymentsIdsByKey.asMap().putIfAbsent(idepotencyKey, paymentId);
  }

  public void invalidateKey(String idepotencyKey) {
    paymentsIdsByKey.invalidate(idepotencyKey);
  }

}
