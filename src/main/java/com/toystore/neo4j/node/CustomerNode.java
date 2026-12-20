package com.toystore.neo4j.node;

import com.toystore.neo4j.rel.BoughtRel;
import com.toystore.neo4j.rel.RatedRel;
import com.toystore.neo4j.rel.ViewedRel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;
import org.springframework.data.neo4j.core.schema.Relationship;

import java.util.ArrayList;
import java.util.List;

@Node("Customer")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CustomerNode {
    @Id
    private String userCode;

    @Builder.Default
    @Relationship(type = "BOUGHT", direction = Relationship.Direction.OUTGOING)
    private List<BoughtRel> boughtToys = new ArrayList<>();

    @Builder.Default
    @Relationship(type = "VIEWED", direction = Relationship.Direction.OUTGOING)
    private List<ViewedRel> viewedToys = new ArrayList<>();

    @Builder.Default
    @Relationship(type = "WISHLISTED", direction = Relationship.Direction.OUTGOING)
    private List<ToyNode> wishlistedToys = new ArrayList<>();

    @Builder.Default
    @Relationship(type = "RATED", direction = Relationship.Direction.OUTGOING)
    private List<RatedRel> ratedToys = new ArrayList<>();
}
