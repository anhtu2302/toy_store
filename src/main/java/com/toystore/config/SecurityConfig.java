package com.toystore.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import com.toystore.security.LoginAttemptFilter;
import com.toystore.security.LoginFailureHandler;
import com.toystore.security.LoginSuccessHandler;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Phân quyền theo vai trò và bảo vệ các form bằng CSRF.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, LoginAttemptFilter loginAttemptFilter,
                                           LoginFailureHandler failureHandler,
                                           LoginSuccessHandler successHandler) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/", "/san-pham/**", "/api/san-pham/**", "/images/**",
                    "/css/**", "/js/**", "/webjars/**", "/dang-nhap", "/dang-ky",
                    "/quen-mat-khau", "/dat-lai-mat-khau", "/loi/403", "/error", "/health",
                    "/actuator/health", "/vnpay/return", "/vnpay/ipn",
                    "/favicon.ico", "/flutter_service_worker.js", "/sw.js", "/.well-known/**"
                ).permitAll()
                .requestMatchers("/admin/nosql/**", "/admin/quan-tri/**").hasRole("ADMIN")
                .requestMatchers("/admin/**").hasAnyRole("ADMIN", "STAFF")
                .requestMatchers("/tai-khoan/**").authenticated()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/dang-nhap")
                .loginProcessingUrl("/dang-nhap")
                .usernameParameter("identifier")
                .passwordParameter("password")
                .successHandler(successHandler)
                .failureHandler(failureHandler)
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/dang-xuat")
                .logoutSuccessUrl("/dang-nhap?logout")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("JSESSIONID", "SESSION")
                .permitAll()
            )
            .exceptionHandling(exceptions -> exceptions.accessDeniedPage("/loi/403"))
            .headers(headers -> headers
                .frameOptions(frame -> frame.sameOrigin()) // cho phép iframe từ cùng origin (Neo4j browser)
            );
        http.addFilterBefore(loginAttemptFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public FilterRegistrationBean<LoginAttemptFilter> disableLoginAttemptServletRegistration(
            LoginAttemptFilter filter) {
        FilterRegistrationBean<LoginAttemptFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

}
