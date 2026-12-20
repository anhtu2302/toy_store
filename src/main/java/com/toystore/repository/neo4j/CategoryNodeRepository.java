package com.toystore.repository.neo4j;

import com.toystore.neo4j.node.CategoryNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface CategoryNodeRepository extends Neo4jRepository<CategoryNode, String> {
    Optional<CategoryNode> findByCategoryCode(String categoryCode);
}
