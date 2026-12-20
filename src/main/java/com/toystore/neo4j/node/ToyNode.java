package com.toystore.neo4j.node;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;
import org.springframework.data.neo4j.core.schema.Relationship;

@Node("Toy")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToyNode {
    @Id
    private String toyCode;
    private String name;
    private String slug;

    @Relationship(type = "IN_CATEGORY", direction = Relationship.Direction.OUTGOING)
    private CategoryNode category;

    @Relationship(type = "MADE_BY", direction = Relationship.Direction.OUTGOING)
    private BrandNode brand;
}
