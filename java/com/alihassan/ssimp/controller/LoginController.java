package com.alihassan.ssimp.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    // Display the confirmation form. Spring Security handles the POST.
    @GetMapping("/logout")
    public String logout() {
        return "logout";
    }
}
