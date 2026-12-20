package com.toystore.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Bộ đếm nguyên tử để sinh mã (KH005, HD007, ...) */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "counters")
public class Counter {
    @Id
    private String id; // e.g. "users", "orders", "reviews", "inventory_logs", "wallet_transactions"
    private long seq;
}
