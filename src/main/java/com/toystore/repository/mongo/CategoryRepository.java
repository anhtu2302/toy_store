package com.toystore.repository.mongo;

import com.toystore.model.Category;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface CategoryRepository extends MongoRepository<Category, String> {
    Optional<Category> findByCategoryCode(String categoryCode);
    Optional<Category> findBySlug(String slug);
    List<Category> findByParentCodeIsNull(); // Danh mục cha
    List<Category> findByParentCode(String parentCode); // Danh mục con
    List<Category> findByIsActive(Boolean isActive);
}
