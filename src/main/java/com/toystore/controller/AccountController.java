package com.toystore.controller;

import com.toystore.form.ForgotPasswordForm;
import com.toystore.form.PasswordChangeForm;
import com.toystore.form.PasswordResetForm;
import com.toystore.form.ProfileForm;
import com.toystore.form.RegistrationForm;
import com.toystore.model.Toy;
import com.toystore.model.User;
import com.toystore.model.Wallet;
import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import com.toystore.security.ToyStoreUserDetails;
import com.toystore.service.AccountService;
import com.toystore.service.GraphDataChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URI;
import java.util.List;
import java.util.Objects;

@Controller
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final ToyRepository toyRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final MongoTemplate mongoTemplate;
    private final ApplicationEventPublisher eventPublisher;

    @GetMapping("/dang-nhap")
    public String login(@AuthenticationPrincipal ToyStoreUserDetails principal) {
        return principal == null ? "account/login" : "redirect:/tai-khoan/ho-so";
    }

    @GetMapping("/dang-ky")
    public String register(Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new RegistrationForm());
        }
        model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
        model.addAttribute("pageTitle", "Tạo tài khoản – ToyStore");
        return "account/register";
    }

    @PostMapping("/dang-ky")
    public String register(@Valid @ModelAttribute("form") RegistrationForm form,
                           BindingResult result, Model model, RedirectAttributes redirectAttributes) {
        if (!Objects.equals(form.getPassword(), form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "password.mismatch", "Mật khẩu xác nhận không khớp.");
        }
        if (form.getBirthYear() != null
                && form.getBirthYear() >= java.time.Year.now().getValue()) {
            result.rejectValue("birthYear", "birthYear.invalid", "Năm sinh phải nhỏ hơn năm hiện tại.");
        }
        if (result.hasErrors()) {
            model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
            model.addAttribute("pageTitle", "Tạo tài khoản – ToyStore");
            return "account/register";
        }
        try {
            accountService.register(form);
        } catch (IllegalArgumentException e) {
            result.reject("registration.invalid", e.getMessage());
            model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
            model.addAttribute("pageTitle", "Tạo tài khoản – ToyStore");
            return "account/register";
        } catch (DuplicateKeyException e) {
            result.reject("registration.duplicate", "Tên đăng nhập, email hoặc số điện thoại vừa được đăng ký.");
            model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
            model.addAttribute("pageTitle", "Tạo tài khoản – ToyStore");
            return "account/register";
        }
        redirectAttributes.addFlashAttribute("registered", true);
        return "redirect:/dang-nhap";
    }

    @GetMapping("/tai-khoan/ho-so")
    public String profile(@AuthenticationPrincipal ToyStoreUserDetails principal, Model model) {
        User user = accountService.requireUser(principal.getUserCode());
        populateProfile(model, user, null);
        model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
        model.addAttribute("pageTitle", "Hồ sơ của tôi – ToyStore");
        return "account/profile";
    }

    @PostMapping("/tai-khoan/ho-so")
    public String updateProfile(@AuthenticationPrincipal ToyStoreUserDetails principal,
                                @Valid @ModelAttribute("form") ProfileForm form,
                                BindingResult result, Model model, RedirectAttributes redirectAttributes) {
        if (form.getBirthYear() != null
                && form.getBirthYear() >= java.time.Year.now().getValue()) {
            result.rejectValue("birthYear", "birthYear.invalid", "Năm sinh phải nhỏ hơn năm hiện tại.");
        }
        User user = accountService.requireUser(principal.getUserCode());
        if (result.hasErrors()) {
            populateProfile(model, user, form);
            model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
            model.addAttribute("pageTitle", "Hồ sơ của tôi – ToyStore");
            return "account/profile";
        }
        try {
            accountService.updateProfile(principal.getUserCode(), form);
        } catch (IllegalArgumentException e) {
            result.reject("profile.invalid", e.getMessage());
            populateProfile(model, user, form);
            model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
            model.addAttribute("pageTitle", "Hồ sơ của tôi – ToyStore");
            return "account/profile";
        } catch (DuplicateKeyException e) {
            result.reject("profile.duplicate", "Số điện thoại đã được một tài khoản khác sử dụng.");
            populateProfile(model, user, form);
            model.addAttribute("birthYearMax", java.time.Year.now().getValue() - 1);
            model.addAttribute("pageTitle", "Hồ sơ của tôi – ToyStore");
            return "account/profile";
        }
        redirectAttributes.addFlashAttribute("accountMessage", "Đã cập nhật hồ sơ.");
        return "redirect:/tai-khoan/ho-so";
    }

    @PostMapping("/tai-khoan/yeu-thich/{toyCode}")
    @Transactional
    public String addWishlist(@PathVariable String toyCode,
                              @AuthenticationPrincipal ToyStoreUserDetails principal,
                              @RequestHeader(value = "Referer", required = false) String referer,
                              HttpServletRequest request, RedirectAttributes redirectAttributes) {
        Toy toy = toyRepository.findByToyCode(toyCode)
            .filter(item -> "AVAILABLE".equals(item.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm."));
        var result = mongoTemplate.updateFirst(
            Query.query(Criteria.where("user_code").is(principal.getUserCode())),
            new Update().addToSet("wishlist", toy.getToyCode()),
            User.class
        );
        if (result.getMatchedCount() == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản.");
        }
        eventPublisher.publishEvent(new GraphDataChangedEvent());
        redirectAttributes.addFlashAttribute("accountMessage", "Đã thêm sản phẩm vào danh sách yêu thích.");
        return "redirect:" + safeReturnTarget(referer, request);
    }

    @PostMapping("/tai-khoan/yeu-thich/{toyCode}/xoa")
    @Transactional
    public String removeWishlist(@PathVariable String toyCode,
                                 @AuthenticationPrincipal ToyStoreUserDetails principal,
                                 RedirectAttributes redirectAttributes) {
        mongoTemplate.updateFirst(
            Query.query(Criteria.where("user_code").is(principal.getUserCode())),
            new Update().pull("wishlist", toyCode),
            User.class
        );
        eventPublisher.publishEvent(new GraphDataChangedEvent());
        redirectAttributes.addFlashAttribute("accountMessage", "Đã xóa sản phẩm khỏi danh sách yêu thích.");
        return "redirect:/tai-khoan/ho-so";
    }

    @GetMapping("/tai-khoan/doi-mat-khau")
    public String changePassword(Model model) {
        model.addAttribute("form", new PasswordChangeForm());
        model.addAttribute("pageTitle", "Đổi mật khẩu – ToyStore");
        return "account/change-password";
    }

    @PostMapping("/tai-khoan/doi-mat-khau")
    public String changePassword(@AuthenticationPrincipal ToyStoreUserDetails principal,
                                 @Valid @ModelAttribute("form") PasswordChangeForm form,
                                 BindingResult result, Model model, RedirectAttributes redirectAttributes) {
        if (!Objects.equals(form.getNewPassword(), form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "password.mismatch", "Mật khẩu xác nhận không khớp.");
        }
        if (result.hasErrors()) {
            model.addAttribute("pageTitle", "Đổi mật khẩu – ToyStore");
            return "account/change-password";
        }
        try {
            accountService.changePassword(
                principal.getUserCode(), form.getCurrentPassword(), form.getNewPassword()
            );
        } catch (IllegalArgumentException e) {
            result.rejectValue("currentPassword", "password.incorrect", e.getMessage());
            model.addAttribute("pageTitle", "Đổi mật khẩu – ToyStore");
            return "account/change-password";
        }
        redirectAttributes.addFlashAttribute("accountMessage", "Đã đổi mật khẩu.");
        return "redirect:/tai-khoan/ho-so";
    }

    @GetMapping("/quen-mat-khau")
    public String forgotPassword(Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new ForgotPasswordForm());
        }
        model.addAttribute("pageTitle", "Quên mật khẩu – ToyStore");
        return "account/forgot-password";
    }

    @PostMapping("/quen-mat-khau")
    public String requestPasswordReset(@Valid @ModelAttribute("form") ForgotPasswordForm form,
                                       BindingResult result, Model model,
                                       RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("pageTitle", "Quên mật khẩu – ToyStore");
            return "account/forgot-password";
        }
        accountService.requestPasswordReset(form.getEmail());
        redirectAttributes.addFlashAttribute(
            "resetRequested", "Nếu email thuộc tài khoản ToyStore, mã OTP sẽ được ghi vào log server."
        );
        return "redirect:/dat-lai-mat-khau?email="
            + java.net.URLEncoder.encode(form.getEmail().trim(), java.nio.charset.StandardCharsets.UTF_8);
    }

    @GetMapping("/dat-lai-mat-khau")
    public String resetPassword(@RequestParam(required = false) String email, Model model) {
        PasswordResetForm form = new PasswordResetForm();
        form.setEmail(email);
        model.addAttribute("form", form);
        model.addAttribute("pageTitle", "Đặt lại mật khẩu – ToyStore");
        return "account/reset-password";
    }

    @PostMapping("/dat-lai-mat-khau")
    public String resetPassword(@Valid @ModelAttribute("form") PasswordResetForm form,
                                BindingResult result, Model model,
                                RedirectAttributes redirectAttributes) {
        if (!Objects.equals(form.getNewPassword(), form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "password.mismatch", "Mật khẩu xác nhận không khớp.");
        }
        if (result.hasErrors()) {
            model.addAttribute("pageTitle", "Đặt lại mật khẩu – ToyStore");
            return "account/reset-password";
        }
        try {
            accountService.resetPassword(form.getEmail(), form.getOtp(), form.getNewPassword());
        } catch (IllegalArgumentException e) {
            result.reject("reset.invalid", e.getMessage());
            model.addAttribute("pageTitle", "Đặt lại mật khẩu – ToyStore");
            return "account/reset-password";
        }
        redirectAttributes.addFlashAttribute("passwordReset", true);
        return "redirect:/dang-nhap";
    }

    @GetMapping("/loi/403")
    public String forbidden(HttpServletResponse response, Model model) {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        model.addAttribute("pageTitle", "Không có quyền truy cập – ToyStore");
        return "error/403";
    }

    private void populateProfile(Model model, User user, ProfileForm submittedForm) {
        ProfileForm form = submittedForm;
        if (form == null) {
            form = new ProfileForm();
            form.setFullName(user.getFullName());
            form.setPhone(user.getPhone());
            form.setGender(user.getGender());
            form.setBirthYear(user.getBirthYear());
            if (user.getAddress() != null) {
                form.setStreet(user.getAddress().getStreet());
                form.setWard(user.getAddress().getWard());
                form.setDistrict(user.getAddress().getDistrict());
                form.setCity(user.getAddress().getCity());
            }
        }
        Wallet wallet = walletRepository.findByUserCode(user.getUserCode()).orElse(null);
        List<Toy> wishlistToys = user.getWishlist() == null || user.getWishlist().isEmpty()
            ? List.of()
            : toyRepository.findByToyCodeIn(user.getWishlist());
        model.addAttribute("form", form);
        model.addAttribute("user", user);
        model.addAttribute("wallet", wallet);
        model.addAttribute("wishlistToys", wishlistToys);
        model.addAttribute("pageTitle", "Hồ sơ của tôi – ToyStore");
    }

    private String safeReturnTarget(String referer, HttpServletRequest request) {
        if (referer == null || referer.isBlank()) {
            return "/tai-khoan/ho-so";
        }
        URI uri;
        try {
            uri = URI.create(referer);
        } catch (IllegalArgumentException e) {
            return "/tai-khoan/ho-so";
        }
        if (!uri.isAbsolute()
                || !request.getServerName().equalsIgnoreCase(uri.getHost())
                || (uri.getPort() != -1 && uri.getPort() != request.getServerPort())
                || uri.getRawPath() == null || !uri.getRawPath().startsWith("/")
                || uri.getRawPath().startsWith("//")) {
            return "/tai-khoan/ho-so";
        }
        String path = uri.getRawPath();
        return path + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
    }
}
