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
public class OrderItem {
    @Field("toy_code")
    private String toyCode;
    @Field("toy_name")
    private String toyName;
    private Integer quantity;
    @Field("unit_price")
    private Long unitPrice;
    @Field("sub_total")
    private Long subTotal;
    @Field("flash_sale")
    private Boolean flashSale;

    public OrderItem(String toyCode, String toyName, Integer quantity, Long unitPrice, Long subTotal) {
        this(toyCode, toyName, quantity, unitPrice, subTotal, null);
    }
}
