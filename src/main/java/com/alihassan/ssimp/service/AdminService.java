package com.alihassan.ssimp.service;

import com.alihassan.ssimp.model.Category;
import com.alihassan.ssimp.model.Suggestion;
import com.alihassan.ssimp.model.User;
import com.alihassan.ssimp.repository.CategoryRepository;
import com.alihassan.ssimp.repository.SuggestionRepository;
import com.alihassan.ssimp.repository.UserRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final SuggestionRepository suggestionRepository;

    public AdminService(UserRepository userRepository, CategoryRepository categoryRepository,
            SuggestionRepository suggestionRepository) {
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.suggestionRepository = suggestionRepository;
    }

    public User requireAdmin(String email) {
        return userRepository.findByEmail(email)
                .filter(User::isActive)
                .filter(account -> account.getRole() == User.Role.ADMIN)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }

    public List<User> accounts() {
        return userRepository.findAllByOrderByRoleAscFullNameAscUserIdAsc();
    }

    public List<Category> categories() {
        return categoryRepository.findAllByOrderByNameAsc();
    }

    public List<Suggestion> suggestions() {
        return suggestionRepository.findAllByOrderByCategory_NameAscStepNumberAscSuggestionIdAsc();
    }

    public Category category(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public Suggestion suggestion(Long id) {
        return suggestionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional
    public void setAccountActive(String email, Long userId, String active) {
        requireAdmin(email);
        if (!"true".equals(active) && !"false".equals(active)) {
            throw new IllegalArgumentException("Choose Activate or Deactivate for the account.");
        }
        User account = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        boolean makeActive = Boolean.parseBoolean(active);
        if (!makeActive && account.getRole() == User.Role.ADMIN) {
            throw new IllegalArgumentException("Administrator accounts cannot be deactivated from this page.");
        }
        account.setActive(makeActive);
        userRepository.saveAndFlush(account);
    }

    @Transactional
    public void saveCategory(String email, Long categoryId, String name) {
        requireAdmin(email);
        Category category = categoryId == null ? new Category() : category(categoryId);
        name = name.strip();
        if (name.isBlank() || name.length() > 100) {
            throw new IllegalArgumentException("Enter a category name using no more than 100 characters.");
        }
        Category existing = categoryRepository.findByNameIgnoreCase(name).orElse(null);
        if (existing != null && !Objects.equals(existing.getCategoryId(), categoryId)) {
            throw new IllegalArgumentException("That category name is already in use.");
        }
        category.setName(name);
        categoryRepository.saveAndFlush(category);
    }

    @Transactional
    public void saveSuggestion(String email, Long suggestionId, Long categoryId,
            String stepNumber, String instruction) {
        requireAdmin(email);
        if (categoryId == null) {
            throw new IllegalArgumentException("Choose a category from the list.");
        }
        Category category = categoryRepository.findByIdForUpdate(categoryId)
                .orElseThrow(() -> new IllegalArgumentException("Choose a category from the list."));
        Suggestion suggestion = suggestionId == null ? new Suggestion() : suggestion(suggestionId);
        int step;
        try {
            step = Integer.parseInt(stepNumber.strip());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Enter a whole step number of 1 or higher.");
        }
        if (step < 1) {
            throw new IllegalArgumentException("Enter a whole step number of 1 or higher.");
        }
        instruction = instruction.strip();
        if (instruction.isBlank() || instruction.length() > 500) {
            throw new IllegalArgumentException("Enter a troubleshooting step using no more than 500 characters.");
        }
        if (suggestionRepository.existsByCategory_CategoryIdAndStepNumberAndSuggestionIdNot(
                categoryId, step, suggestionId == null ? 0L : suggestionId)) {
            throw new IllegalArgumentException("That category already has a step with this number. Choose another number or edit the existing step.");
        }
        suggestion.setCategory(category);
        suggestion.setStepNumber(step);
        suggestion.setInstruction(instruction);
        suggestionRepository.saveAndFlush(suggestion);
    }
}
