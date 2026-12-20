package com.toystore.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "wallet_transactions")
public class WalletTransaction {
    @Id
    private String id;
    @Field("txn_code")
    @Indexed(unique = true)
    private String txnCode;
    @Field("wallet_code")
    private String walletCode;
    @Field("user_code")
    private String userCode;
    private String type; // TOP_UP, PAYMENT, REFUND
    private String method; // DIRECT, VNPAY_SANDBOX (nullable)
    @Field("vnp_txn_no")
    private String vnpTxnNo; // nullable
    private String status; // PENDING, COMPLETED, CANCELLED; nullable for old sample rows
    private Long amount; // dương: credit, âm: debit
    @Field("balance_before")
    private Long balanceBefore;
    @Field("balance_after")
    private Long balanceAfter;
    @Field("order_code")
    private String orderCode; // nullable
    private String note;
    @Field("created_at")
    private Date createdAt;
}
