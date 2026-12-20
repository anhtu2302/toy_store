package com.toystore.controller;

import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.service.ToyCatalogService;
import com.toystore.security.ToyStoreUserDetails;
import com.toystore.service.RecommendationService;
import com.toystore.service.FlashSaleService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@RequiredArgsConstructor
public class HomeController {

    private final ToyCatalogService catalogService;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final RecommendationService recommendationService;
    private final FlashSaleService flashSaleService;

    @GetMapping("/")
    public String home(@AuthenticationPrincipal ToyStoreUserDetails principal, Model model) {
        model.addAttribute("categories", categoryRepository.findByIsActive(true));
        model.addAttribute("brands", brandRepository.findByIsActive(true));
        model.addAttribute("newArrivals", catalogService.findAvailableBySort("newest", 4));
        model.addAttribute("bestSellers", catalogService.findAvailableBySort("best-selling", 4));
        model.addAttribute("saleToys", catalogService.findOnSale(4));
        model.addAttribute("personalizedToys", recommendationService.forCustomer(
            principal == null ? null : principal.getUserCode(), 4));
        model.addAttribute("recentToys", recommendationService.recent(
            principal == null ? null : principal.getUserCode(), 4));
        model.addAttribute("flashOffers", flashSaleService.activeOffers());
        model.addAttribute("pageTitle", "ToyStore – Thiên đường đồ chơi");
        return "index";
    }

    @GetMapping("/health")
    public String health() {
        return "redirect:/actuator/health";
    }
}
