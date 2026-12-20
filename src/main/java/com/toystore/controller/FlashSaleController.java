package com.toystore.controller;

import com.toystore.service.FlashSaleService;
import com.toystore.security.ToyStoreUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
@RequiredArgsConstructor
public class FlashSaleController {
    private final FlashSaleService flashSaleService;

    @PostMapping("/api/flash-sale/{toyCode}/reserve")
    @ResponseBody
    public ResponseEntity<?> reserve(@PathVariable String toyCode,
                                     @AuthenticationPrincipal ToyStoreUserDetails principal) {
        try {
            return ResponseEntity.ok(flashSaleService.reserve(toyCode, principal.getUserCode()));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError(exception.getMessage()));
        }
    }

    public record ApiError(String message) {}
}
