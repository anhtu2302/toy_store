package com.toystore.controller;

import com.toystore.security.ToyStoreUserDetails;
import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.CartRepository;
import com.toystore.repository.mongo.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
@RequiredArgsConstructor
public class GlobalViewModelAdvice {

    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final CartRepository cartRepository;
    private final WalletRepository walletRepository;

    @ModelAttribute("categories")
    public java.util.List<com.toystore.model.Category> activeCategories() {
        return categoryRepository.findByIsActive(true);
    }

    @ModelAttribute("brands")
    public java.util.List<com.toystore.model.Brand> activeBrands() {
        return brandRepository.findByIsActive(true);
    }

    @ModelAttribute("accountPrincipal")
    public ToyStoreUserDetails accountPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        return principal instanceof ToyStoreUserDetails userDetails ? userDetails : null;
    }

    @ModelAttribute("headerCartCount")
    public int headerCartCount() {
        ToyStoreUserDetails principal = accountPrincipal();
        return principal == null ? 0 : cartRepository.findByUserCode(principal.getUserCode())
            .map(cart -> cart.getItems() == null ? 0 : cart.getItems().stream()
                .mapToInt(item -> item.getQuantity() == null ? 0 : item.getQuantity()).sum())
            .orElse(0);
    }

    @ModelAttribute("headerWalletBalance")
    public long headerWalletBalance() {
        ToyStoreUserDetails principal = accountPrincipal();
        return principal == null ? 0L : walletRepository.findByUserCode(principal.getUserCode())
            .map(wallet -> wallet.getBalance() == null ? 0L : wallet.getBalance())
            .orElse(0L);
    }
}
