package com.toystore.neo4j.rel;

import com.toystore.neo4j.node.ToyNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.neo4j.core.schema.RelationshipId;
import org.springframework.data.neo4j.core.schema.RelationshipProperties;
import org.springframework.data.neo4j.core.schema.TargetNode;

import java.time.LocalDateTime;

/** Khách đã xem sản phẩm */
@RelationshipProperties
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ViewedRel {
    @RelationshipId
    private Long id;
    @TargetNode
    private ToyNode toy;
    private Integer count;
    private LocalDateTime lastAt;
}
