package com.toystore.controller;

import com.toystore.model.Review;
import com.toystore.model.Toy;
import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.ReviewRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.service.ToyCatalogService;
import com.toystore.service.NoSqlActivityService;
import com.toystore.service.RecommendationService;
import com.toystore.security.ToyStoreUserDetails;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.io.IOException;
import java.util.List;

@Controller
@RequiredArgsConstructor
public class ProductController {

    private final ToyCatalogService catalogService;
    private final ToyRepository toyRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final ReviewRepository reviewRepository;
    private final RecommendationService recommendationService;
    private final NoSqlActivityService noSqlActivityService;

    @GetMapping("/san-pham")
    public String catalog(
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) String category,
        @RequestParam(required = false) String brand,
        @RequestParam(required = false) Integer age,
        @RequestParam(required = false) Long minPrice,
        @RequestParam(required = false) Long maxPrice,
        @RequestParam(required = false) Boolean inStock,
        @RequestParam(required = false) Boolean onSale,
        @RequestParam(defaultValue = "newest") String sort,
        @RequestParam(defaultValue = "0") int page,
        Model model,
        @AuthenticationPrincipal ToyStoreUserDetails principal
    ) {
        if (age != null && (age < 0 || age > 18)) {
            throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Độ tuổi phải nằm trong khoảng 0–18."
            );
        }
        if ((minPrice != null && minPrice < 0) || (maxPrice != null && maxPrice < 0)
                || (minPrice != null && maxPrice != null && minPrice > maxPrice)) {
            throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Khoảng giá không hợp lệ."
            );
        }
        if (keyword != null && keyword.length() > 100) {
            throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Từ khóa tìm kiếm không được vượt quá 100 ký tự."
            );
        }
        Page<Toy> results = catalogService.search(
            keyword, category, brand, age, minPrice, maxPrice, inStock, onSale, sort, page
        );
        model.addAttribute("page", results);
        noSqlActivityService.recordSearch(keyword,
            principal == null ? null : principal.getUserCode(),
            (int) Math.min(Integer.MAX_VALUE, results.getTotalElements()));
        model.addAttribute("categories", categoryRepository.findByIsActive(true));
        model.addAttribute("brands", brandRepository.findByIsActive(true));
        model.addAttribute("keyword", keyword);
        model.addAttribute("selectedCategory", category);
        model.addAttribute("selectedBrand", brand);
        model.addAttribute("age", age);
        model.addAttribute("minPrice", minPrice);
        model.addAttribute("maxPrice", maxPrice);
        model.addAttribute("inStock", inStock);
        model.addAttribute("onSale", onSale);
        model.addAttribute("sort", sort);
        model.addAttribute("pageTitle", hasText(keyword)
            ? "Tìm kiếm: " + keyword + " – ToyStore"
            : "Sản phẩm đồ chơi – ToyStore");
        return "catalog";
    }

    @GetMapping("/san-pham/{slug}")
    public String detail(@org.springframework.web.bind.annotation.PathVariable String slug,
                         Model model, HttpServletResponse response,
                         @AuthenticationPrincipal ToyStoreUserDetails principal) throws IOException {
        Toy toy = toyRepository.findBySlug(slug)
            .filter(item -> "AVAILABLE".equals(item.getStatus()))
            .orElse(null);
        if (toy == null) {
            response.sendError(HttpStatus.NOT_FOUND.value());
            return null;
        }

        List<Review> reviews = reviewRepository.findByToyCodeOrderByCreatedAtDesc(toy.getToyCode())
            .stream()
            .filter(review -> review.getStatus() == null || "VISIBLE".equals(review.getStatus()))
            .toList();
        List<Toy> related = recommendationService.similarByCategory(toy.getToyCode(), 4);
        List<Toy> boughtTogether = recommendationService.boughtTogether(toy.getToyCode(), 4);
        noSqlActivityService.recordProductView(toy.getToyCode(),
            principal == null ? null : principal.getUserCode());

        model.addAttribute("toy", toy);
        model.addAttribute("reviews", reviews);
        model.addAttribute("relatedToys", related);
        model.addAttribute("boughtTogether", boughtTogether);
        model.addAttribute("recentToys", recommendationService.recent(
            principal == null ? null : principal.getUserCode(), 4));
        model.addAttribute("categories", categoryRepository.findByIsActive(true));
        model.addAttribute("brands", brandRepository.findByIsActive(true));
        model.addAttribute("pageTitle", toy.getName() + " – ToyStore");
        return "product-detail";
    }

    @GetMapping("/api/san-pham/goi-y")
    @ResponseBody
    public List<ProductSuggestion> suggestions(@RequestParam(defaultValue = "") String q) {
        return catalogService.suggestions(q, 6).stream()
            .map(toy -> new ProductSuggestion(toy.getName(), toy.getSlug(), toy.getSalePrice()))
            .toList();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public record ProductSuggestion(String name, String slug, Long price) {}
}
