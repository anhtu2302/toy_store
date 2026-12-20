package com.toystore.controller;

import com.toystore.repository.mongo.WalletRepository;
import com.toystore.repository.mongo.WalletTransactionRepository;
import com.toystore.security.ToyStoreUserDetails;
import com.toystore.service.WalletService;
import com.toystore.service.VnpayService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
public class WalletController {

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final WalletService walletService;
    private final VnpayService vnpayService;

    @Value("${toystore.wallet.min-topup:10000}")
    private long minTopUp;

    @Value("${toystore.wallet.max-topup:20000000}")
    private long maxTopUp;

    @GetMapping("/tai-khoan/vi")
    public String wallet(@AuthenticationPrincipal ToyStoreUserDetails principal, Model model) {
        model.addAttribute("wallet", walletRepository.findByUserCode(principal.getUserCode()).orElse(null));
        model.addAttribute("transactions", transactionRepository.findByUserCodeOrderByCreatedAtDesc(
            principal.getUserCode(), PageRequest.of(0, 30, Sort.by(Sort.Direction.DESC, "createdAt"))));
        model.addAttribute("minTopUp", minTopUp);
        model.addAttribute("maxTopUp", maxTopUp);
        model.addAttribute("vnpayEnabled", vnpayService.isConfigured());
        model.addAttribute("topUpToken", java.util.UUID.randomUUID().toString());
        model.addAttribute("pageTitle", "Ví của tôi – ToyStore");
        return "wallet";
    }

    @PostMapping("/tai-khoan/vi/nap")
    public String topUp(@AuthenticationPrincipal ToyStoreUserDetails principal,
                        @RequestParam long amount, @RequestParam String requestToken,
                        RedirectAttributes redirectAttributes) {
        try {
            walletService.directTopUp(principal.getUserCode(), amount, requestToken);
            redirectAttributes.addFlashAttribute("accountMessage", "Nạp tiền thành công.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("accountMessage", exception.getMessage());
        }
        return "redirect:/tai-khoan/vi";
    }

    @PostMapping("/tai-khoan/vi/nap-vnpay")
    public String topUpWithVnpay(@AuthenticationPrincipal ToyStoreUserDetails principal,
                                 @RequestParam long amount,
                                 @RequestParam String requestToken,
                                 HttpServletRequest request,
                                 RedirectAttributes redirectAttributes) {
        try {
            return "redirect:" + vnpayService.createWalletTopUpUrl(
                principal.getUserCode(), amount, requestToken, request.getRemoteAddr());
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirectAttributes.addFlashAttribute("accountError", exception.getMessage());
            return "redirect:/tai-khoan/vi";
        }
    }
}
