package com.toystore.service;

import java.time.Instant;

public record OrderStatusChangedEvent(String orderCode, String fromStatus, String toStatus,
                                      String changedBy, Instant changedAt) {
}
