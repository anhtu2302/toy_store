package com.toystore.model;

import com.toystore.model.embedded.BrandRef;
import com.toystore.model.embedded.CategoryRef;
import com.toystore.model.embedded.RatingSummary;
import com.toystore.model.embedded.ToySpecs;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.index.TextIndexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.Date;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "toys")
public class Toy {
    @Id
    private String id;
    @Field("toy_code")
    @Indexed(unique = true)
    private String toyCode;
    @Indexed(unique = true)
    private String slug;
    @TextIndexed
    private String name;
    private String description;
    @Field("base_price")
    private Long basePrice;
    @Field("discount_percent")
    private Integer discountPercent;
    @Field("sale_price")
    private Long salePrice;
    @Field("stock_quantity")
    private Integer stockQuantity;
    @Field("sold_count")
    private Integer soldCount;
    private CategoryRef category; // embedded
    private BrandRef brand; // embedded
    private ToySpecs specs; // embedded
    @TextIndexed
    private List<String> tags;
    private List<String> images;
    @Field("rating_summary")
    private RatingSummary ratingSummary; // embedded
    @Field("search_text")
    private String searchText; // text không dấu để tìm kiếm
    @Field("created_at")
    private Date createdAt;
    private String status; // AVAILABLE, HIDDEN
}
