package com.alihassan.ssimp.controller;

import com.alihassan.ssimp.model.Category;
import com.alihassan.ssimp.model.Suggestion;
import com.alihassan.ssimp.service.AdminService;
import java.security.Principal;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping({"", "/", "/home"})
    public String home() {
        return "admin-home";
    }

    @GetMapping("/accounts")
    public String accounts(Model model) {
        model.addAttribute("accounts", adminService.accounts());
        return "admin-accounts";
    }

    @PostMapping("/accounts/{userId}/status")
    public String setAccountActive(@PathVariable Long userId,
            @RequestParam(defaultValue = "") String active, Principal principal,
            RedirectAttributes redirectAttributes) {
        try {
            adminService.setAccountActive(principal.getName(), userId, active);
            redirectAttributes.addFlashAttribute("success",
                    "true".equals(active) ? "The account is now active." : "The account is now inactive.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/admin/accounts";
    }

    @GetMapping("/categories")
    public String categories(Model model) {
        model.addAttribute("categories", adminService.categories());
        return "admin-categories";
    }

    @GetMapping("/categories/new")
    public String newCategory(Model model) {
        return categoryForm(model, null, "");
    }

    @GetMapping("/categories/{categoryId}/edit")
    public String editCategory(@PathVariable Long categoryId, Model model) {
        Category category = adminService.category(categoryId);
        return categoryForm(model, categoryId, category.getName());
    }

    @PostMapping({"/categories", "/categories/{categoryId}"})
    public String saveCategory(@PathVariable(required = false) Long categoryId,
            @RequestParam(defaultValue = "") String name, Principal principal,
            Model model, RedirectAttributes redirectAttributes) {
        try {
            adminService.saveCategory(principal.getName(), categoryId, name);
            redirectAttributes.addFlashAttribute("success", "The category has been saved.");
            return "redirect:/admin/categories";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("error", exception.getMessage());
        } catch (DataIntegrityViolationException exception) {
            model.addAttribute("error", "That category name is already in use. Choose another name.");
        }
        return categoryForm(model, categoryId, name);
    }

    private String categoryForm(Model model, Long categoryId, String name) {
        model.addAttribute("categoryId", categoryId);
        model.addAttribute("name", name);
        model.addAttribute("pageTitle", categoryId == null ? "Add a category" : "Edit category");
        return "admin-category-form";
    }

    @GetMapping("/suggestions")
    public String suggestions(Model model) {
        model.addAttribute("suggestions", adminService.suggestions());
        return "admin-suggestions";
    }

    @GetMapping("/suggestions/new")
    public String newSuggestion(Model model) {
        return suggestionForm(model, null, null, "1", "");
    }

    @GetMapping("/suggestions/{suggestionId}/edit")
    public String editSuggestion(@PathVariable Long suggestionId, Model model) {
        Suggestion suggestion = adminService.suggestion(suggestionId);
        return suggestionForm(model, suggestionId, suggestion.getCategory().getCategoryId(),
                suggestion.getStepNumber().toString(), suggestion.getInstruction());
    }

    @PostMapping({"/suggestions", "/suggestions/{suggestionId}"})
    public String saveSuggestion(@PathVariable(required = false) Long suggestionId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(defaultValue = "") String stepNumber,
            @RequestParam(defaultValue = "") String instruction,
            Principal principal, Model model, RedirectAttributes redirectAttributes) {
        try {
            adminService.saveSuggestion(principal.getName(), suggestionId, categoryId,
                    stepNumber, instruction);
            redirectAttributes.addFlashAttribute("success", "The troubleshooting step has been saved.");
            return "redirect:/admin/suggestions";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("error", exception.getMessage());
        } catch (DataIntegrityViolationException exception) {
            model.addAttribute("error", "The step could not be saved. Check the category and step number, then try again.");
        }
        return suggestionForm(model, suggestionId, categoryId, stepNumber, instruction);
    }

    private String suggestionForm(Model model, Long suggestionId, Long categoryId,
            String stepNumber, String instruction) {
        model.addAttribute("suggestionId", suggestionId);
        model.addAttribute("categoryId", categoryId);
        model.addAttribute("stepNumber", stepNumber);
        model.addAttribute("instruction", instruction);
        model.addAttribute("categories", adminService.categories());
        model.addAttribute("pageTitle", suggestionId == null ? "Add a troubleshooting step" : "Edit troubleshooting step");
        return "admin-suggestion-form";
    }
}
