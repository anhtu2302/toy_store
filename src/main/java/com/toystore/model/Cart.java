package com.toystore.model;

import com.toystore.model.embedded.CartItem;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.Date;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "carts")
public class Cart {
    @Id
    private String id;
    @Field("cart_id")
    private String cartId;
    @Field("user_code")
    @Indexed(unique = true)
    private String userCode;
    private List<CartItem> items;
    @Field("updated_at")
    private Date updatedAt;
}
