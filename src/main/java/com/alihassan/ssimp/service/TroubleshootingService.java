package com.alihassan.ssimp.service;

import com.alihassan.ssimp.model.Category;
import com.alihassan.ssimp.model.Suggestion;
import com.alihassan.ssimp.repository.CategoryRepository;
import com.alihassan.ssimp.repository.SuggestionRepository;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TroubleshootingService {

    private final CategoryRepository categoryRepository;
    private final SuggestionRepository suggestionRepository;
    private final OllamaClient ollamaClient;

    public TroubleshootingService(CategoryRepository categoryRepository,
            SuggestionRepository suggestionRepository, OllamaClient ollamaClient) {
        this.categoryRepository = categoryRepository;
        this.suggestionRepository = suggestionRepository;
        this.ollamaClient = ollamaClient;
    }

    public record Suggestions(String source, String message, List<String> steps) {
    }

    public Suggestions suggest(String categoryId, String title, String description) {
        title = title.strip();
        description = description.strip();
        if (title.isBlank() || title.length() > 150) {
            throw new IllegalArgumentException("Enter a title using no more than 150 characters.");
        }
        if (description.isBlank() || description.length() > 5000) {
            throw new IllegalArgumentException("Describe the problem using no more than 5,000 characters.");
        }
        Long id;
        try {
            id = Long.valueOf(categoryId);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Choose a category from the list.");
        }
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Choose a category from the list."));
        List<String> savedSteps = suggestionRepository
                .findByCategory_CategoryIdOrderByStepNumberAscSuggestionIdAsc(id)
                .stream().map(Suggestion::getInstruction).toList();
        OllamaClient.Reply reply = ollamaClient.generate(category.getName(), title, description, savedSteps);
        if (!reply.steps().isEmpty()) {
            return new Suggestions("AI", reply.message(), reply.steps());
        }
        String fallback = savedSteps.isEmpty()
                ? " You can still submit your ticket."
                : " The saved steps are shown instead. You can still submit your ticket.";
        return new Suggestions(savedSteps.isEmpty() ? "NONE" : "SAVED",
                reply.message() + fallback, savedSteps);
    }
}
