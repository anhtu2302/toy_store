package com.toystore.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "categories")
public class Category {
    @Id
    private String id;
    @Field("category_code")
    @Indexed(unique = true)
    private String categoryCode;
    private String name;
    @Indexed(unique = true)
    private String slug;
    @Field("parent_code")
    private String parentCode; // null nếu là danh mục cha
    @Field("child_categories")
    private List<String> childCategories; // list of category_code
    private String description;
    @Field("recommended_age")
    private String recommendedAge;
    @Field("is_active")
    private Boolean isActive;
}
