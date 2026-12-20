package com.toystore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;
import org.springframework.data.neo4j.repository.config.EnableNeo4jRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * ToyStore – Website bán đồ chơi trực tuyến
 * Đồ án môn CSDL NoSQL – 4 CSDL: MongoDB, Redis, Neo4j, Cassandra
 *
 * Repository scan tách biệt để tránh xung đột giữa MongoDB và Neo4j:
 *   MongoDB repos: com.toystore.repository.mongo
 *   Neo4j repos  : com.toystore.repository.neo4j
 */
@SpringBootApplication
@EnableMongoRepositories(basePackages = "com.toystore.repository.mongo")
@EnableNeo4jRepositories(basePackages = "com.toystore.repository.neo4j")
@EnableScheduling
public class ToyStoreApplication {

    public static void main(String[] args) {
        SpringApplication.run(ToyStoreApplication.class, args);
    }
}
