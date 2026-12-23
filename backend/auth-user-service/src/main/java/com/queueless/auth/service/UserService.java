package com.queueless.auth.service;

import com.queueless.auth.dto.UpdateProfileRequest;
import com.queueless.auth.dto.UserResponse;
import com.queueless.auth.entity.User;
import com.queueless.auth.exception.ResourceNotFoundException;
import com.queueless.auth.repository.UserRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Provides profile retrieval, self-service updates, and admin user listing.
 */
@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(String email) {
        return UserResponse.from(findByEmailOrThrow(email));
    }

    @Transactional
    public UserResponse updateCurrentUser(String email, UpdateProfileRequest request) {
        User user = findByEmailOrThrow(email);
        user.setName(request.name().trim());
        user.setPhone(request.phone().trim());
        User updated = userRepository.save(user);
        return UserResponse.from(updated);
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(UserResponse::from)
                .toList();
    }

    private User findByEmailOrThrow(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
