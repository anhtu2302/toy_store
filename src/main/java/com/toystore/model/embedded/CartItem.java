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
public class CartItem {
    @Field("toy_code")
    private String toyCode;
    @Field("toy_name")
    private String toyName;
    private String thumbnail;
    @Field("unit_price")
    private Long unitPrice;
    private Integer quantity;
    @Field("sub_total")
    private Long subTotal;
}
