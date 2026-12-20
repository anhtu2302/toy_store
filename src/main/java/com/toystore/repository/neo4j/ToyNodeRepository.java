package com.toystore.repository.neo4j;

import com.toystore.neo4j.node.ToyNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.data.neo4j.repository.query.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ToyNodeRepository extends Neo4jRepository<ToyNode, String> {
    Optional<ToyNode> findByToyCode(String toyCode);

    /** Khách mua món này cũng mua: collaborative filtering */
    @Query("""
        MATCH (:Customer)-[:BOUGHT]->(t:Toy {toyCode: $toyCode})<-[:BOUGHT]-(other:Customer)
        MATCH (other)-[:BOUGHT]->(rec:Toy)
        WHERE rec.toyCode <> $toyCode
        RETURN rec, count(*) AS score
        ORDER BY score DESC LIMIT $limit
        """)
    List<ToyNode> findFrequentlyBoughtTogether(String toyCode, int limit);

    /** Sản phẩm tương tự cùng danh mục */
    @Query("""
        MATCH (t:Toy {toyCode: $toyCode})-[:IN_CATEGORY]->(c:Category)<-[:IN_CATEGORY]-(similar:Toy)
        WHERE similar.toyCode <> $toyCode
        RETURN similar LIMIT $limit
        """)
    List<ToyNode> findSimilarByCategory(String toyCode, int limit);

    /** Gợi ý cho customer dựa trên lịch sử mua */
    @Query("""
        MATCH (c:Customer {userCode: $userCode})-[:BOUGHT]->(t:Toy)-[:IN_CATEGORY]->(cat:Category)
        MATCH (rec:Toy)-[:IN_CATEGORY]->(cat)
        WHERE NOT (c)-[:BOUGHT]->(rec)
        RETURN rec, count(*) AS score
        ORDER BY score DESC LIMIT $limit
        """)
    List<ToyNode> findRecommendedForCustomer(String userCode, int limit);
}
