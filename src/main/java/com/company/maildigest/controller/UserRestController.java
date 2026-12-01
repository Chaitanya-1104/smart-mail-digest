package com.company.maildigest.controller;

import com.company.maildigest.entity.User;
import com.company.maildigest.repository.UserRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
public class UserRestController {

    private final UserRepository userRepository;

    public UserRestController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * GET /api/users — list all users
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> getUsers(
            @AuthenticationPrincipal String authenticatedEmail) {
        List<User> users = userRepository.findByEmailIgnoreCase(authenticatedEmail)
                .map(List::of)
                .orElseGet(List::of);

        List<Map<String, Object>> data = users.stream().map(u -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", u.getId());
            item.put("email", u.getEmail());
            item.put("isActive", u.getIsActive());
            item.put("createdAt", u.getCreatedAt());
            return item;
        }).collect(Collectors.toList());

        Map<String, Object> response = new HashMap<>();
        response.put("users", data);
        response.put("total", data.size());
        return ResponseEntity.ok(response);
    }
}