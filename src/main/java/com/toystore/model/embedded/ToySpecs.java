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
public class ToySpecs {
    @Field("age_range")
    private String ageRange;
    @Field("min_age")
    private Integer minAge;
    private String material;
    @Field("pieces_count")
    private Integer piecesCount;
    @Field("weight_gram")
    private Integer weightGram;
    @Field("battery_required")
    private Boolean batteryRequired;
}
