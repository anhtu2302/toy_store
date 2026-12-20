package com.toystore.repository.neo4j;

import com.toystore.neo4j.node.BrandNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface BrandNodeRepository extends Neo4jRepository<BrandNode, String> {
    Optional<BrandNode> findByBrandCode(String brandCode);
}
