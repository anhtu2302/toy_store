package com.toystore.service;

import com.toystore.model.Cart;
import com.toystore.model.Toy;
import com.toystore.model.embedded.CartItem;
import com.toystore.repository.mongo.CartRepository;
import com.toystore.repository.mongo.ToyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final ToyRepository toyRepository;
    private final StringRedisTemplate redisTemplate;

    public Cart getCart(String userCode) {
        return cartRepository.findByUserCode(userCode)
            .orElseGet(() -> Cart.builder()
                .cartId("CART_" + userCode)
                .userCode(userCode)
                .items(new ArrayList<>())
                .updatedAt(new Date())
                .build());
    }

    @Transactional
    public Cart addItem(String userCode, String toyCode, int quantity) {
        if (quantity < 1 || quantity > 99) {
            throw new IllegalArgumentException("Số lượng phải từ 1 đến 99.");
        }
        Toy toy = requireAvailableToy(toyCode);
        Cart cart = getCart(userCode);
        List<CartItem> items = cart.getItems() == null ? new ArrayList<>() : new ArrayList<>(cart.getItems());
        CartItem existing = items.stream().filter(item -> toyCode.equals(item.getToyCode())).findFirst().orElse(null);
        int nextQuantity = quantity + (existing == null ? 0 : existing.getQuantity());
        if (nextQuantity > toy.getStockQuantity()) {
            throw new IllegalArgumentException("Số lượng vượt quá tồn kho hiện tại.");
        }
        if (existing == null) {
            items.add(toCartItem(toy, nextQuantity));
        } else {
            items.set(items.indexOf(existing), toCartItem(toy, nextQuantity));
        }
        cart.setItems(items);
        cart.setUpdatedAt(new Date());
        Cart saved = cartRepository.save(cart);
        refreshRedisCache(saved);
        return saved;
    }

    @Transactional
    public Cart setQuantity(String userCode, String toyCode, int quantity) {
        if (quantity < 1 || quantity > 99) {
            throw new IllegalArgumentException("Số lượng phải từ 1 đến 99.");
        }
        Cart cart = getCart(userCode);
        List<CartItem> items = cart.getItems() == null ? new ArrayList<>() : new ArrayList<>(cart.getItems());
        int itemIndex = -1;
        for (int i = 0; i < items.size(); i++) {
            if (toyCode.equals(items.get(i).getToyCode())) {
                itemIndex = i;
                break;
            }
        }
        if (itemIndex < 0) {
            throw new IllegalArgumentException("Sản phẩm không có trong giỏ hàng.");
        }
        Toy toy = requireAvailableToy(toyCode);
        if (quantity > toy.getStockQuantity()) {
            throw new IllegalArgumentException("Số lượng vượt quá tồn kho hiện tại.");
        }
        items.set(itemIndex, toCartItem(toy, quantity));
        cart.setItems(items);
        cart.setUpdatedAt(new Date());
        Cart saved = cartRepository.save(cart);
        refreshRedisCache(saved);
        return saved;
    }

    @Transactional
    public Cart removeItem(String userCode, String toyCode) {
        Cart cart = getCart(userCode);
        List<CartItem> items = cart.getItems() == null ? new ArrayList<>() : new ArrayList<>(cart.getItems());
        items.removeIf(item -> toyCode.equals(item.getToyCode()));
        cart.setItems(items);
        cart.setUpdatedAt(new Date());
        Cart saved = cartRepository.save(cart);
        refreshRedisCache(saved);
        return saved;
    }

    private Toy requireAvailableToy(String toyCode) {
        Toy toy = toyRepository.findByToyCode(toyCode)
            .filter(item -> "AVAILABLE".equals(item.getStatus()))
            .orElseThrow(() -> new IllegalArgumentException("Sản phẩm hiện không khả dụng."));
        if (toy.getStockQuantity() == null || toy.getStockQuantity() <= 0) {
            throw new IllegalArgumentException("Sản phẩm đã hết hàng.");
        }
        return toy;
    }

    private CartItem toCartItem(Toy toy, int quantity) {
        long unitPrice = toy.getSalePrice() == null ? toy.getBasePrice() : toy.getSalePrice();
        return CartItem.builder()
            .toyCode(toy.getToyCode())
            .toyName(toy.getName())
            .thumbnail(toy.getImages() == null || toy.getImages().isEmpty()
                ? "/images/toys/placeholder.svg" : toy.getImages().get(0))
            .unitPrice(unitPrice)
            .quantity(quantity)
            .subTotal(Math.multiplyExact(unitPrice, quantity))
            .build();
    }

    private void refreshRedisCache(Cart cart) {
        Cart cacheSnapshot = Cart.builder()
            .userCode(cart.getUserCode())
            .items(cart.getItems() == null ? List.of() : List.copyOf(cart.getItems()))
            .build();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeRedisCache(cacheSnapshot);
                }
            });
        } else {
            writeRedisCache(cacheSnapshot);
        }
    }

    private void writeRedisCache(Cart cart) {
        String key = "cache:cart:" + cart.getUserCode();
        try {
            redisTemplate.delete(key);
            if (cart.getItems() != null) {
                for (CartItem item : cart.getItems()) {
                    redisTemplate.opsForHash().put(key, item.getToyCode(), item.getQuantity().toString());
                }
            }
            redisTemplate.expire(key, java.time.Duration.ofHours(1));
        } catch (DataAccessException exception) {
            log.warn("Redis cache giỏ hàng không khả dụng; dữ liệu bền vững vẫn được lưu trong MongoDB.", exception);
        }
    }
}
