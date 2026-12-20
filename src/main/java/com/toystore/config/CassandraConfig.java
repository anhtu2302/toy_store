package com.toystore.config;

import org.springframework.context.annotation.Configuration;

/**
 * Cassandra: Phase 1 chỉ dùng CqlSession raw (inject từ auto-config).
 * Keyspace toystore_log được tạo bởi DataSeederService khi khởi động.
 * Phase 6: bổ sung @EnableCassandraRepositories khi thêm Spring Data entities.
 */
@Configuration
public class CassandraConfig {
    // Cấu hình đọc từ application.yml:
    //   spring.cassandra.contact-points, local-datacenter, schema-action: none
    // CqlSession bean được Spring Boot auto-configure.
}
