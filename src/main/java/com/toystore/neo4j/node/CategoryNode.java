package com.toystore.neo4j.node;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;
import org.springframework.data.neo4j.core.schema.Relationship;

@Node("Category")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CategoryNode {
    @Id
    private String categoryCode;
    private String name;

    /** Danh mục con CHILD_OF danh mục cha */
    @Relationship(type = "CHILD_OF", direction = Relationship.Direction.OUTGOING)
    private CategoryNode parent;
}
