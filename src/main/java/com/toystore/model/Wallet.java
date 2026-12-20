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
@Document(collection = "wallets")
public class Wallet {
    @Id
    private String id;
    @Field("wallet_code")
    @Indexed(unique = true)
    private String walletCode;
    @Field("user_code")
    @Indexed(unique = true)
    private String userCode;
    private Long balance; // Số dư ví (đơn vị: đồng)
    private String status; // ACTIVE
    @Field("updated_at")
    private Date updatedAt;
}
