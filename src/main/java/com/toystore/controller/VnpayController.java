package com.toystore.controller;

import com.toystore.service.VnpayService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class VnpayController {
    private final VnpayService vnpayService;

    @GetMapping("/vnpay/return")
    public String paymentReturn(@RequestParam Map<String, String> parameters,
                                RedirectAttributes attributes) {
        VnpayService.CallbackResult result = vnpayService.processCallback(parameters);
        attributes.addFlashAttribute(result.paid() ? "accountMessage" : "accountError", result.message());
        if (result.reference() != null && result.reference().matches("HD\\d{3,}")) {
            return "redirect:/tai-khoan/don-hang/" + result.reference();
        }
        return "redirect:/tai-khoan/vi";
    }

    @GetMapping(value = "/vnpay/ipn", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, String>> ipn(@RequestParam Map<String, String> parameters) {
        VnpayService.CallbackResult result = vnpayService.processCallback(parameters);
        String code = result.accepted() ? "00"
            : result.message().contains("Chữ ký") ? "97"
            : result.message().contains("Số tiền") ? "04"
            : result.message().contains("Không tìm thấy") ? "01" : "99";
        Map<String, String> body = new LinkedHashMap<>();
        body.put("RspCode", code);
        body.put("Message", result.accepted() ? "Confirm Success" : result.message());
        return ResponseEntity.ok(body);
    }
}
