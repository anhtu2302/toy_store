package com.toystore.controller;

import com.toystore.model.Cart;
import com.toystore.model.embedded.CartItem;
import com.toystore.security.ToyStoreUserDetails;
import com.toystore.service.CartService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Controller
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @GetMapping("/gio-hang")
    public String cart(@AuthenticationPrincipal ToyStoreUserDetails principal, Model model) {
        Cart cart = cartService.getCart(principal.getUserCode());
        List<CartItem> items = cart.getItems() == null ? List.of() : cart.getItems();
        long subtotal = items.stream().mapToLong(item -> item.getSubTotal() == null ? 0L : item.getSubTotal()).sum();
        model.addAttribute("cart", cart);
        model.addAttribute("cartItems", items);
        model.addAttribute("subtotal", subtotal);
        model.addAttribute("pageTitle", "Giỏ hàng – ToyStore");
        return "cart";
    }

    @PostMapping("/api/gio-hang/items")
    @ResponseBody
    public CartResult addItem(@AuthenticationPrincipal ToyStoreUserDetails principal,
                              @RequestBody CartItemRequest request) {
        Cart cart = cartService.addItem(principal.getUserCode(), request.toyCode(), request.quantity());
        return CartResult.from(cart);
    }

    @PutMapping("/api/gio-hang/items/{toyCode}")
    @ResponseBody
    public CartResult setQuantity(@AuthenticationPrincipal ToyStoreUserDetails principal,
                                 @PathVariable String toyCode, @RequestBody QuantityRequest request) {
        return CartResult.from(cartService.setQuantity(principal.getUserCode(), toyCode, request.quantity()));
    }

    @DeleteMapping("/api/gio-hang/items/{toyCode}")
    @ResponseBody
    public CartResult removeItem(@AuthenticationPrincipal ToyStoreUserDetails principal,
                                @PathVariable String toyCode) {
        return CartResult.from(cartService.removeItem(principal.getUserCode(), toyCode));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> apiError(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(new ApiError(exception.getReason()));
    }

    public record CartItemRequest(String toyCode, int quantity) {}
    public record QuantityRequest(int quantity) {}
    public record ApiError(String message) {}
    public record CartResult(int itemCount, long subtotal, List<CartLineResult> items) {
        static CartResult from(Cart cart) {
            List<CartItem> items = cart.getItems() == null ? List.of() : cart.getItems();
            int itemCount = items.stream().mapToInt(item -> item.getQuantity() == null ? 0 : item.getQuantity()).sum();
            long subtotal = items.stream().mapToLong(item -> item.getSubTotal() == null ? 0 : item.getSubTotal()).sum();
            List<CartLineResult> lines = items.stream()
                .map(item -> new CartLineResult(item.getToyCode(), item.getQuantity(), item.getUnitPrice(), item.getSubTotal()))
                .toList();
            return new CartResult(itemCount, subtotal, lines);
        }
    }
    public record CartLineResult(String toyCode, int quantity, long unitPrice, long subTotal) {}
}
