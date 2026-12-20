package com.toystore.controller;

import com.toystore.form.CheckoutForm;
import com.toystore.form.ReviewForm;
import com.toystore.model.Order;
import com.toystore.model.embedded.OrderItem;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ReviewRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.security.ToyStoreUserDetails;
import com.toystore.service.CartService;
import com.toystore.service.OrderService;
import com.toystore.service.ReviewService;
import com.toystore.service.VnpayService;
import com.toystore.service.NoSqlActivityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequiredArgsConstructor
public class OrderController {

    private final CartService cartService;
    private final OrderService orderService;
    private final ReviewService reviewService;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final VnpayService vnpayService;
    private final NoSqlActivityService noSqlActivityService;

    @GetMapping("/thanh-toan")
    public String checkout(@AuthenticationPrincipal ToyStoreUserDetails principal, Model model) {
        var cart = cartService.getCart(principal.getUserCode());
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            return "redirect:/gio-hang";
        }
        CheckoutForm form = new CheckoutForm();
        form.setRequestToken(java.util.UUID.randomUUID().toString());
        form.setPaymentMethod("COD");
        model.addAttribute("form", form);
        populateCheckoutModel(principal.getUserCode(), cart.getItems(), model);
        return "checkout";
    }

    @PostMapping("/api/thanh-toan/voucher-preview")
    @ResponseBody
    public ResponseEntity<?> previewVoucher(@AuthenticationPrincipal ToyStoreUserDetails principal,
                                            @RequestBody VoucherPreviewRequest request) {
        try {
            return ResponseEntity.ok(orderService.previewVoucher(
                principal.getUserCode(), request.voucherCode()));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
        }
    }

    private void populateCheckoutModel(String userCode, List<com.toystore.model.embedded.CartItem> items, Model model) {
        List<com.toystore.model.embedded.CartItem> safeItems = items == null ? List.of() : items;
        long subtotal = safeItems.stream().mapToLong(item -> item.getSubTotal() == null ? 0L : item.getSubTotal()).sum();
        long shippingFee = subtotal >= 500_000L || subtotal == 0L ? 0L : 30_000L;
        long walletBalance = walletRepository.findByUserCode(userCode)
            .map(wallet -> wallet.getBalance() == null ? 0L : wallet.getBalance())
            .orElse(0L);
        model.addAttribute("cartItems", safeItems);
        model.addAttribute("checkoutSubtotal", subtotal);
        model.addAttribute("checkoutShippingFee", shippingFee);
        model.addAttribute("checkoutTotal", subtotal + shippingFee);
        model.addAttribute("customerUser", userRepository.findByUserCode(userCode).orElse(null));
        model.addAttribute("walletBalance", walletBalance);
        model.addAttribute("vnpayConfigured", vnpayService.isConfigured());
        model.addAttribute("pageTitle", "Thanh toán – ToyStore");
    }

    @PostMapping("/thanh-toan")
    public String checkout(@AuthenticationPrincipal ToyStoreUserDetails principal,
                           @Valid @ModelAttribute("form") CheckoutForm form,
                           BindingResult result, Model model, RedirectAttributes redirectAttributes,
                           HttpServletRequest request) {
        if (result.hasErrors()) {
            populateCheckoutModel(principal.getUserCode(), cartService.getCart(principal.getUserCode()).getItems(), model);
            return "checkout";
        }
        if ("VNPAY".equalsIgnoreCase(form.getPaymentMethod()) && !vnpayService.isConfigured()) {
            result.reject("checkout.failed", "VNPay Sandbox chưa được cấu hình.");
            populateCheckoutModel(principal.getUserCode(), cartService.getCart(principal.getUserCode()).getItems(), model);
            return "checkout";
        }
        try {
            Order order = orderService.checkout(principal.getUserCode(), form);
            if ("VNPAY".equals(order.getPaymentMethod())) {
                return "redirect:" + vnpayService.createOrderPaymentUrl(order, request.getRemoteAddr());
            }
            redirectAttributes.addFlashAttribute("orderMessage", "Đặt hàng thành công.");
            return "redirect:/tai-khoan/don-hang/" + order.getOrderCode();
        } catch (IllegalArgumentException exception) {
            result.reject("checkout.failed", exception.getMessage());
            populateCheckoutModel(principal.getUserCode(), cartService.getCart(principal.getUserCode()).getItems(), model);
            return "checkout";
        }
    }

    @GetMapping("/tai-khoan/don-hang")
    public String orderHistory(@AuthenticationPrincipal ToyStoreUserDetails principal,
                               @RequestParam(defaultValue = "0") int page, Model model) {
        if (page < 0 || page > 10000) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Số trang không hợp lệ."
            );
        }
        model.addAttribute("orders", orderRepository.findByCustomerUserCode(principal.getUserCode(),
            PageRequest.of(page, 10, Sort.by(Sort.Direction.DESC, "orderDate"))));
        model.addAttribute("pageTitle", "Đơn hàng của tôi – ToyStore");
        return "orders";
    }

    @GetMapping("/tai-khoan/don-hang/{orderCode}")
    public String orderDetail(@PathVariable String orderCode,
                              @AuthenticationPrincipal ToyStoreUserDetails principal, Model model) {
        Order order = orderService.requireCustomerOrder(orderCode, principal.getUserCode());
        List<String> reviewedToyCodes = reviewRepository.findByUserCode(principal.getUserCode()).stream()
            .map(review -> review.getToyCode())
            .toList();
        model.addAttribute("order", order);
        model.addAttribute("timeline", noSqlActivityService.orderTimeline(order));
        model.addAttribute("reviewedToyCodes", reviewedToyCodes);
        model.addAttribute("reviewForm", new ReviewForm());
        model.addAttribute("pageTitle", "Đơn " + orderCode + " – ToyStore");
        return "order-detail";
    }

    @PostMapping("/tai-khoan/don-hang/{orderCode}/huy")
    public String cancelOrder(@PathVariable String orderCode,
                              @AuthenticationPrincipal ToyStoreUserDetails principal,
                              @RequestParam String reason, RedirectAttributes redirectAttributes) {
        try {
            orderService.cancelOrder(orderCode, principal.getUserCode(), reason, false);
            redirectAttributes.addFlashAttribute("orderMessage", "Đơn hàng đã được hủy.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("orderError", exception.getMessage());
        }
        return "redirect:/tai-khoan/don-hang/" + orderCode;
    }

    @PostMapping("/tai-khoan/don-hang/{orderCode}/danh-gia")
    public String review(@PathVariable String orderCode,
                         @AuthenticationPrincipal ToyStoreUserDetails principal,
                         @Valid @ModelAttribute("reviewForm") ReviewForm form,
                         BindingResult result, RedirectAttributes redirectAttributes) {
        if (!orderCode.equals(form.getOrderCode())) {
            redirectAttributes.addFlashAttribute("orderError", "Mã đơn đánh giá không hợp lệ.");
            return "redirect:/tai-khoan/don-hang/" + orderCode;
        }
        if (result.hasErrors()) {
            redirectAttributes.addFlashAttribute("orderError", "Nội dung đánh giá chưa hợp lệ.");
            return "redirect:/tai-khoan/don-hang/" + orderCode;
        }
        try {
            reviewService.create(principal.getUserCode(), form);
            redirectAttributes.addFlashAttribute("orderMessage", "Cảm ơn bạn đã đánh giá sản phẩm.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("orderError", exception.getMessage());
        }
        return "redirect:/tai-khoan/don-hang/" + orderCode;
    }

    @PostMapping("/tai-khoan/don-hang/{orderCode}/mua-lai")
    public String reorder(@PathVariable String orderCode,
                          @AuthenticationPrincipal ToyStoreUserDetails principal,
                          RedirectAttributes redirectAttributes) {
        try {
            Order order = orderService.requireCustomerOrder(orderCode, principal.getUserCode());
            for (OrderItem item : order.getItems()) {
                cartService.addItem(principal.getUserCode(), item.getToyCode(), item.getQuantity());
            }
            redirectAttributes.addFlashAttribute("accountMessage", "Sản phẩm còn hàng đã được thêm vào giỏ.");
            return "redirect:/gio-hang";
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("accountMessage", exception.getMessage());
            return "redirect:/tai-khoan/don-hang/" + orderCode;
        }
    }

    public record VoucherPreviewRequest(String voucherCode) {}
    public record ApiError(String message) {}
}
