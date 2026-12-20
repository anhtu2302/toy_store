package com.toystore.service;

import com.toystore.model.Order;
import com.toystore.model.Review;
import com.toystore.model.Toy;
import com.toystore.model.User;
import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ReviewRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.mongo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class GraphSyncService {
    private final Neo4jClient neo4j;
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final ToyRepository toyRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;

    public void sync() {
        neo4j.query("CREATE CONSTRAINT IF NOT EXISTS FOR (n:Brand) REQUIRE n.brandCode IS UNIQUE").run();
        neo4j.query("CREATE CONSTRAINT IF NOT EXISTS FOR (n:Category) REQUIRE n.categoryCode IS UNIQUE").run();
        neo4j.query("CREATE CONSTRAINT IF NOT EXISTS FOR (n:Toy) REQUIRE n.toyCode IS UNIQUE").run();
        neo4j.query("CREATE CONSTRAINT IF NOT EXISTS FOR (n:Customer) REQUIRE n.userCode IS UNIQUE").run();

        brandRepository.findAll().forEach(brand -> neo4j.query(
                "MERGE (b:Brand {brandCode: $code}) SET b.name = $name")
            .bind(brand.getBrandCode()).to("code").bind(brand.getName()).to("name").run());
        categoryRepository.findAll().forEach(category -> {
            neo4j.query("MERGE (c:Category {categoryCode: $code}) SET c.name = $name")
                .bind(category.getCategoryCode()).to("code").bind(category.getName()).to("name").run();
            neo4j.query("""
                MATCH (c:Category {categoryCode: $code})-[r:CHILD_OF]->()
                DELETE r
                """).bind(category.getCategoryCode()).to("code").run();
            if (category.getParentCode() != null) {
                neo4j.query("""
                    MATCH (child:Category {categoryCode: $child})
                    MATCH (parent:Category {categoryCode: $parent})
                    MERGE (child)-[:CHILD_OF]->(parent)
                    """).bind(category.getCategoryCode()).to("child")
                    .bind(category.getParentCode()).to("parent").run();
            }
        });
        for (Toy toy : toyRepository.findAll()) {
            neo4j.query("MERGE (t:Toy {toyCode: $code}) SET t.name = $name, t.slug = $slug")
                .bind(toy.getToyCode()).to("code").bind(toy.getName()).to("name")
                .bind(toy.getSlug()).to("slug").run();
            neo4j.query("""
                MATCH (t:Toy {toyCode: $code})-[r:IN_CATEGORY|MADE_BY]->()
                DELETE r
                """).bind(toy.getToyCode()).to("code").run();
            if (toy.getCategory() != null) {
                neo4j.query("""
                    MATCH (t:Toy {toyCode: $toy}), (c:Category {categoryCode: $category})
                    MERGE (t)-[:IN_CATEGORY]->(c)
                    """).bind(toy.getToyCode()).to("toy")
                    .bind(toy.getCategory().getCategoryCode()).to("category").run();
            }
            if (toy.getBrand() != null) {
                neo4j.query("""
                    MATCH (t:Toy {toyCode: $toy}), (b:Brand {brandCode: $brand})
                    MERGE (t)-[:MADE_BY]->(b)
                    """).bind(toy.getToyCode()).to("toy")
                    .bind(toy.getBrand().getBrandCode()).to("brand").run();
            }
        }

        userRepository.findAll().forEach(user -> {
            neo4j.query("MERGE (:Customer {userCode: $code})")
                .bind(user.getUserCode()).to("code").run();
            neo4j.query("""
                MATCH (:Customer {userCode: $code})-[r:WISHLISTED]->()
                DELETE r
                """).bind(user.getUserCode()).to("code").run();
            if (user.getWishlist() != null) {
                for (String toyCode : user.getWishlist()) {
                    neo4j.query("""
                        MATCH (c:Customer {userCode: $customer}), (t:Toy {toyCode: $toy})
                        MERGE (c)-[:WISHLISTED]->(t)
                        """).bind(user.getUserCode()).to("customer").bind(toyCode).to("toy").run();
                }
            }
        });

        neo4j.query("MATCH (:Customer)-[r:BOUGHT|RATED]->() DELETE r").run();
        Map<String, PurchaseAggregate> purchases = new HashMap<>();
        for (Order order : orderRepository.findAll()) {
            if (!"COMPLETED".equals(order.getStatus()) || order.getCustomer() == null
                    || order.getItems() == null) continue;
            for (var item : order.getItems()) {
                String key = order.getCustomer().getUserCode() + "|" + item.getToyCode();
                PurchaseAggregate current = purchases.getOrDefault(key, new PurchaseAggregate(0, order));
                Order latestOrder = order.getOrderDate().after(current.lastOrder().getOrderDate())
                    ? order : current.lastOrder();
                purchases.put(key, new PurchaseAggregate(current.quantity() + item.getQuantity(), latestOrder));
            }
        }
        purchases.forEach((key, aggregate) -> {
            String[] codes = key.split("\\|", 2);
            neo4j.query("""
                MATCH (c:Customer {userCode: $customer}), (t:Toy {toyCode: $toy})
                MERGE (c)-[r:BOUGHT]->(t)
                SET r.qty = $quantity, r.lastAt = datetime($lastAt)
                """).bind(codes[0]).to("customer").bind(codes[1]).to("toy")
                .bind(aggregate.quantity()).to("quantity")
                .bind(aggregate.lastOrder().getOrderDate().toInstant().toString()).to("lastAt").run();
        });

        for (Review review : reviewRepository.findAll()) {
            if (review.getStatus() != null && !"VISIBLE".equals(review.getStatus())) continue;
            neo4j.query("""
                MATCH (c:Customer {userCode: $customer}), (t:Toy {toyCode: $toy})
                MERGE (c)-[r:RATED]->(t)
                SET r.rating = $rating
                """).bind(review.getUserCode()).to("customer").bind(review.getToyCode()).to("toy")
                .bind(review.getRating()).to("rating").run();
        }
    }

    private record PurchaseAggregate(int quantity, Order lastOrder) {}
}
