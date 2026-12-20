package com.toystore.neo4j.node;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;

@Node("Brand")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrandNode {
    @Id
    private String brandCode;
    private String name;
}
