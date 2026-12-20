package com.toystore.service;

import com.toystore.form.ProfileForm;
import com.toystore.form.RegistrationForm;
import com.toystore.model.User;
import com.toystore.model.Wallet;
import com.toystore.model.embedded.Address;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.WalletRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Year;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@Service
@Slf4j
@RequiredArgsConstructor
public class AccountService {

    private static final int OTP_MAX_ATTEMPTS = 5;
    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final DataSeederService dataSeederService;
    private final StringRedisTemplate redisTemplate;

    @Value("${toystore.security.demo-otp:true}")
    private boolean demoOtp;

    @Transactional
    public User register(RegistrationForm form) {
        String username = form.getUsername().trim().toLowerCase(Locale.ROOT);
        String email = form.getEmail().trim().toLowerCase(Locale.ROOT);
        String phone = form.getPhone().trim();

        if (form.getBirthYear() == null || form.getBirthYear() >= Year.now().getValue()) {
            throw new IllegalArgumentException("Năm sinh phải nhỏ hơn năm hiện tại.");
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new IllegalArgumentException("Tên đăng nhập đã được sử dụng.");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("Email đã được sử dụng.");
        }
        if (userRepository.existsByPhone(phone)) {
            throw new IllegalArgumentException("Số điện thoại đã được sử dụng.");
        }

        long sequence = dataSeederService.nextSequence("users");
        String userCode = String.format(Locale.ROOT, "KH%03d", sequence);
        User user = User.builder()
            .userCode(userCode)
            .username(username)
            .password(passwordEncoder.encode(form.getPassword()))
            .fullName(form.getFullName().trim())
            .gender(form.getGender())
            .birthYear(form.getBirthYear())
            .email(email)
            .phone(phone)
            .role("CUSTOMER")
            .address(Address.builder().street("").ward("").district("").city("").build())
            .wishlist(List.of())
            .createdAt(new Date())
            .status("ACTIVE")
            .build();
        userRepository.save(user);

        walletRepository.save(Wallet.builder()
            .walletCode("WAL_" + userCode)
            .userCode(userCode)
            .balance(0L)
            .status("ACTIVE")
            .updatedAt(new Date())
            .build());
        return user;
    }

    @Transactional
    public void updateProfile(String userCode, ProfileForm form) {
        User user = requireUser(userCode);
        if (form.getBirthYear() == null || form.getBirthYear() >= Year.now().getValue()) {
            throw new IllegalArgumentException("Năm sinh phải nhỏ hơn năm hiện tại.");
        }
        if (!form.getPhone().trim().equals(user.getPhone())
                && userRepository.existsByPhoneAndUserCodeNot(form.getPhone().trim(), userCode)) {
            throw new IllegalArgumentException("Số điện thoại đã được một tài khoản khác sử dụng.");
        }
        user.setFullName(form.getFullName().trim());
        user.setPhone(form.getPhone().trim());
        user.setGender(form.getGender());
        user.setBirthYear(form.getBirthYear());
        user.setAddress(Address.builder()
            .street(clean(form.getStreet()))
            .ward(clean(form.getWard()))
            .district(clean(form.getDistrict()))
            .city(clean(form.getCity()))
            .build());
        userRepository.save(user);
    }

    public User requireUser(String userCode) {
        return userRepository.findByUserCode(userCode)
            .orElseThrow(() -> new IllegalStateException("Không tìm thấy tài khoản hiện tại."));
    }

    public void changePassword(String userCode, String currentPassword, String newPassword) {
        User user = requireUser(userCode);
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new IllegalArgumentException("Mật khẩu hiện tại không chính xác.");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    public void requestPasswordReset(String email) {
        String normalizedEmail = normalizeEmail(email);
        userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(user -> {
            String otp = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
            redisTemplate.opsForValue().set(otpKey(normalizedEmail), otp, OTP_TTL);
            redisTemplate.opsForValue().set(attemptKey(normalizedEmail), "0", OTP_TTL);
            if (demoOtp) {
                log.info("[OTP demo] Mã khôi phục cho {}: {}", normalizedEmail, otp);
            }
        });
    }

    public void resetPassword(String email, String otp, String newPassword) {
        String normalizedEmail = normalizeEmail(email);
        String attemptsKey = attemptKey(normalizedEmail);
        String attemptValue = redisTemplate.opsForValue().get(attemptsKey);
        int attempts = attemptValue == null ? 0 : Integer.parseInt(attemptValue);
        if (attempts >= OTP_MAX_ATTEMPTS) {
            throw new IllegalArgumentException("Bạn đã nhập sai OTP quá số lần cho phép. Hãy yêu cầu mã mới.");
        }

        String storedOtp = redisTemplate.opsForValue().get(otpKey(normalizedEmail));
        if (storedOtp == null) {
            throw new IllegalArgumentException("Mã OTP không tồn tại hoặc đã hết hạn.");
        }
        if (!storedOtp.equals(otp)) {
            Long nextAttempt = redisTemplate.opsForValue().increment(attemptsKey);
            if (nextAttempt == null) {
                throw new IllegalStateException("Không thể cập nhật số lần thử OTP trong Redis.");
            }
            if (nextAttempt == 1) {
                redisTemplate.expire(attemptsKey, OTP_TTL);
            }
            throw new IllegalArgumentException("Mã OTP không chính xác.");
        }

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
            .orElseThrow(() -> new IllegalArgumentException("Email không thuộc tài khoản nào."));
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        redisTemplate.delete(List.of(otpKey(normalizedEmail), attemptsKey));
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập email.");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String otpKey(String email) {
        return "otp:" + email;
    }

    private String attemptKey(String email) {
        return "otp:attempts:" + email;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
