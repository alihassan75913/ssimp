package com.alihassan.ssimp.controller;

import com.alihassan.ssimp.service.TroubleshootingService;
import com.alihassan.ssimp.service.TroubleshootingService.Suggestions;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TroubleshootingController {

    private final TroubleshootingService troubleshootingService;

    public TroubleshootingController(TroubleshootingService troubleshootingService) {
        this.troubleshootingService = troubleshootingService;
    }

    @PostMapping("/user/tickets/suggestions")
    public ResponseEntity<Suggestions> suggest(
            @RequestParam(defaultValue = "") String categoryId,
            @RequestParam(defaultValue = "") String title,
            @RequestParam(defaultValue = "") String description) {
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(troubleshootingService.suggest(categoryId, title, description));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                    .body(new Suggestions("ERROR", exception.getMessage(), List.of()));
        }
    }
}
