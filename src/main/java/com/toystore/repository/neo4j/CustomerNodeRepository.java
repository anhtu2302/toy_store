package com.toystore.repository.neo4j;

import com.toystore.neo4j.node.CustomerNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.data.neo4j.repository.query.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface CustomerNodeRepository extends Neo4jRepository<CustomerNode, String> {
    Optional<CustomerNode> findByUserCode(String userCode);

    /** Lấy danh sách khách mua sản phẩm cùng loại với customer */
    @Query("""
        MATCH (c:Customer {userCode: $userCode})-[:BOUGHT]->(t:Toy)<-[:BOUGHT]-(other:Customer)
        WHERE c <> other
        RETURN other LIMIT 10
        """)
    List<CustomerNode> findSimilarCustomers(String userCode);
}
