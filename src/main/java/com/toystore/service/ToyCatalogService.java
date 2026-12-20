package com.toystore.service;

import com.toystore.model.Toy;
import com.toystore.repository.mongo.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ToyCatalogService {

    private static final int PAGE_SIZE = 12;

    private final MongoTemplate mongoTemplate;
    private final CategoryRepository categoryRepository;

    public Page<Toy> search(String keyword, String categorySlug, String brandCode,
                            Integer age, Long minPrice, Long maxPrice,
                            Boolean inStock, Boolean onSale, String sortName, int requestedPage) {
        List<Criteria> filters = new ArrayList<>();
        filters.add(Criteria.where("status").is("AVAILABLE"));

        if (hasText(keyword)) {
            String normalized = normalize(keyword.trim());
            String rawPattern = Pattern.quote(keyword.trim());
            filters.add(new Criteria().orOperator(
                Criteria.where("search_text").regex(Pattern.quote(normalized), "i"),
                Criteria.where("name").regex(rawPattern, "i"),
                Criteria.where("tags").regex(rawPattern, "i"),
                Criteria.where("brand.name").regex(rawPattern, "i"),
                Criteria.where("category.name").regex(rawPattern, "i")
            ));
        }

        if (hasText(categorySlug)) {
            categoryRepository.findBySlug(categorySlug)
                .or(() -> categoryRepository.findByCategoryCode(categorySlug))
                .ifPresentOrElse(category -> {
                    List<String> codes = new ArrayList<>();
                    codes.add(category.getCategoryCode());
                    if (category.getChildCategories() != null) {
                        codes.addAll(category.getChildCategories());
                    }
                    filters.add(Criteria.where("category.category_code").in(codes));
                }, () -> filters.add(Criteria.where("category.category_code").is("__no_such_category__")));
        }
        if (hasText(brandCode)) {
            filters.add(Criteria.where("brand.brand_code").is(brandCode));
        }
        if (age != null && age >= 0 && age <= 18) {
            filters.add(new Criteria().orOperator(
                Criteria.where("specs.min_age").lte(age),
                new Criteria().andOperator(
                    Criteria.where("specs.min_age").exists(false),
                    Criteria.where("specs.age_range").regex("(^|\\D)" + age + "(\\D|$)")
                )
            ));
        }
        if (minPrice != null && minPrice >= 0) {
            filters.add(Criteria.where("sale_price").gte(minPrice));
        }
        if (maxPrice != null && maxPrice >= 0) {
            filters.add(Criteria.where("sale_price").lte(maxPrice));
        }
        if (Boolean.TRUE.equals(inStock)) {
            filters.add(Criteria.where("stock_quantity").gt(0));
        }
        if (Boolean.TRUE.equals(onSale)) {
            filters.add(Criteria.where("discount_percent").gt(0));
        }

        Criteria criteria = new Criteria().andOperator(filters);
        Sort sort = sortFor(sortName);
        Pageable pageable = PageRequest.of(Math.max(0, requestedPage), PAGE_SIZE, sort);
        List<Toy> content = mongoTemplate.find(new Query(criteria).with(pageable), Toy.class);
        long total = mongoTemplate.count(new Query(criteria), Toy.class);
        return new PageImpl<>(content, pageable, total);
    }

    public List<Toy> findAvailableBySort(String sortName, int limit) {
        Query query = new Query(Criteria.where("status").is("AVAILABLE"))
            .with(sortFor(sortName))
            .limit(Math.max(1, limit));
        return mongoTemplate.find(query, Toy.class);
    }

    public List<Toy> findOnSale(int limit) {
        Query query = new Query(new Criteria().andOperator(
            Criteria.where("status").is("AVAILABLE"),
            Criteria.where("discount_percent").gt(0)
        )).with(sortFor("price-asc")).limit(Math.max(1, limit));
        return mongoTemplate.find(query, Toy.class);
    }

    public List<Toy> suggestions(String keyword, int limit) {
        if (!hasText(keyword)) {
            return List.of();
        }
        return search(keyword, null, null, null, null, null, null, null, "newest", 0)
            .getContent().stream().limit(Math.max(1, limit)).toList();
    }

    private Sort sortFor(String sortName) {
        if (sortName == null) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        return switch (sortName) {
            case "best-selling" -> Sort.by(Sort.Direction.DESC, "soldCount");
            case "price-asc" -> Sort.by(Sort.Direction.ASC, "salePrice");
            case "price-desc" -> Sort.by(Sort.Direction.DESC, "salePrice");
            case "rating" -> Sort.by(Sort.Direction.DESC, "ratingSummary.average");
            default -> Sort.by(Sort.Direction.DESC, "createdAt");
        };
    }

    private String normalize(String value) {
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
        return decomposed.replace('đ', 'd').replace('Đ', 'd').toLowerCase(Locale.ROOT);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
