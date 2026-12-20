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
public class InventoryLogItem {
    @Field("toy_code")
    private String toyCode;
    @Field("quantity_added")
    private Integer quantityAdded;
    @Field("import_price")
    private Long importPrice;
}
