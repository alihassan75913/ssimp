package com.alihassan.ssimp.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class HomeController {

    @GetMapping({"/", "/index.html"})
    public String home(Authentication authentication) {
       
        // not from the sign-in page the person selected.
        if (hasRole(authentication, "AGENT")) {
            return "redirect:/agent/tickets";
        }
        if (hasRole(authentication, "ADMIN")) {
            return "redirect:/admin/home";
        }
        if (hasRole(authentication, "USER")) {
            return "redirect:/user/home";
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping("/user/home")
    public String userHome() {
        return "user-home";
    }

    @GetMapping("/admin/home")
    public String adminHome() {
        return "admin-home";
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }
}
