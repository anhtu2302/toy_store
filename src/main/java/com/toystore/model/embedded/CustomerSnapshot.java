package com.toystore.model.embedded;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.mapping.Field;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CustomerSnapshot {
    @Field("user_code")
    private String userCode;
    @Field("full_name")
    private String fullName;
    private String phone;
    private String city;
    @Field("shipping_address")
    private String shippingAddress;
}
