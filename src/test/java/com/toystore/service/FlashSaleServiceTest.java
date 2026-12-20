package com.toystore.service;

import com.toystore.model.Cart;
import com.toystore.repository.mongo.ToyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Instant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashSaleServiceTest {
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> values;
    @Mock private ToyRepository toyRepository;
    @Mock private CartService cartService;
    @InjectMocks private FlashSaleService flashSaleService;

    @Test
    void reservationCanConsumeTheLastAvailableUnit() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("flashsale:TOY001:price")).thenReturn("5000");
        when(values.get("flashsale:TOY001:ends"))
            .thenReturn(Instant.now().plusSeconds(60).toString());
        when(redis.execute(any(RedisScript.class), anyList())).thenReturn(0L);
        when(cartService.addItem("KH001", "TOY001", 1)).thenReturn(Cart.builder().build());

        FlashSaleService.Reservation reservation = flashSaleService.reserve("TOY001", "KH001");

        assertEquals(0L, reservation.remaining());
        verify(cartService).addItem("KH001", "TOY001", 1);
    }

    @Test
    void soldOutReservationDoesNotMutateTheCart() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("flashsale:TOY001:price")).thenReturn("5000");
        when(values.get("flashsale:TOY001:ends"))
            .thenReturn(Instant.now().plusSeconds(60).toString());
        when(redis.execute(any(RedisScript.class), anyList())).thenReturn(-2L);

        assertThrows(IllegalArgumentException.class,
            () -> flashSaleService.reserve("TOY001", "KH001"));

        verify(cartService, never()).addItem(eq("KH001"), eq("TOY001"), eq(1));
    }
}
