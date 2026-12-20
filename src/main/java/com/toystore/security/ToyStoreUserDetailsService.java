package com.toystore.security;

import com.toystore.model.User;
import com.toystore.repository.mongo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ToyStoreUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String identifier) throws UsernameNotFoundException {
        User user = userRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(
            identifier.trim(), identifier.trim()
        ).orElseThrow(() -> new UsernameNotFoundException("Không tìm thấy tài khoản."));
        return new ToyStoreUserDetails(user);
    }
}
