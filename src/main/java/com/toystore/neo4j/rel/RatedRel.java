package com.toystore.neo4j.rel;

import com.toystore.neo4j.node.ToyNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.neo4j.core.schema.RelationshipId;
import org.springframework.data.neo4j.core.schema.RelationshipProperties;
import org.springframework.data.neo4j.core.schema.TargetNode;

/** Khách đã đánh giá sản phẩm */
@RelationshipProperties
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RatedRel {
    @RelationshipId
    private Long id;
    @TargetNode
    private ToyNode toy;
    private Integer rating; // 1-5
}
