package com.alihassan.ssimp.controller;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {

    @GetMapping("/login")
    public String chooseLogin(Principal principal) {
        return principal == null ? "login-choice" : "redirect:/";
    }

    @GetMapping("/login/user")
    public String userLogin(Principal principal, Model model) {
        return showLogin("user", "User sign in", "Your support requests.",
                "Sign in to submit a ticket or check a request you have already sent.",
                principal, model);
    }

    @GetMapping("/login/agent")
    public String agentLogin(Principal principal, Model model) {
        return showLogin("agent", "Support agent sign in", "Your ticket queue.",
                "Sign in with your support agent account to view support requests.",
                principal, model);
    }

    @GetMapping("/login/admin")
    public String adminLogin(Principal principal, Model model) {
        return showLogin("admin", "Administrator sign in", "Administration.",
                "Sign in with your administrator account.", principal, model);
    }

    private String showLogin(String area, String heading, String introHeading,
            String introText, Principal principal, Model model) {
        if (principal != null) {
            return "redirect:/";
        }
        model.addAttribute("loginArea", area);
        model.addAttribute("loginHeading", heading);
        model.addAttribute("introHeading", introHeading);
        model.addAttribute("introText", introText);
        return "login";
    }

    
    @GetMapping("/logout")
    public String logout() {
        return "logout";
    }
}
