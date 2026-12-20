package com.toystore.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "reviews")
@CompoundIndex(name = "user_toy_unique", def = "{'user_code': 1, 'toy_code': 1}", unique = true)
public class Review {
    @Id
    private String id;
    @Field("review_code")
    @Indexed(unique = true)
    private String reviewCode;
    @Field("toy_code")
    private String toyCode;
    @Field("order_code")
    private String orderCode;
    @Field("user_code")
    private String userCode;
    @Field("full_name")
    private String fullName;
    private Integer rating; // 1-5
    private String comment;
    private String status; // VISIBLE (mặc định), HIDDEN
    @Field("created_at")
    private Date createdAt;
}
