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
@Document(collection = "vouchers")
public class Voucher {
    @Id
    private String id;
    @Field("voucher_code")
    @Indexed(unique = true)
    private String voucherCode;
    private String title;
    @Field("discount_type")
    private String discountType; // FIXED, PERCENT
    @Field("discount_value")
    private Long discountValue;
    @Field("min_order_value")
    private Long minOrderValue;
    @Field("usage_limit")
    private Integer usageLimit;
    @Field("used_count")
    private Integer usedCount;
    @Field("end_date")
    private Date endDate;
    @Field("is_active")
    private Boolean isActive;
}
