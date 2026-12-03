package com.bank.transfersearch.controller;

import com.bank.transfersearch.dto.AnalyzeResponseDTO;
import com.bank.transfersearch.dto.ContactDTO;
import com.bank.transfersearch.dto.RecommendResponseDTO;
import com.bank.transfersearch.dto.SearchResponseDTO;
import com.bank.transfersearch.dto.TransferEventDTO;
import com.bank.transfersearch.service.ContactService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/contacts")
@RequiredArgsConstructor
@Tag(name = "Contact API", description = "Endpoints for managing and searching contacts")
public class ContactController {

    private final ContactService contactService;

    @PostMapping
    @Operation(summary = "Add a new transfer contact")
    public ResponseEntity<ContactDTO> addContact(@RequestBody ContactDTO contactDTO) {
        ContactDTO savedContact = contactService.addContact(contactDTO);
        return ResponseEntity.ok(savedContact);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing transfer contact (full update)")
    public ResponseEntity<ContactDTO> updateContact(@PathVariable Long id,
                                                    @RequestBody ContactDTO contactDTO) {
        return ResponseEntity.ok(contactService.updateContact(id, contactDTO));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a transfer contact (idempotent, 404 when never existed)")
    public ResponseEntity<Void> deleteContact(@PathVariable Long id, @RequestParam Long userId) {
        contactService.deleteContact(id, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/search")
    @Operation(summary = "Search contacts using Elasticsearch")
    public ResponseEntity<SearchResponseDTO> searchContacts(
            @RequestParam Long userId,
            @RequestParam String keyword) {

        SearchResponseDTO response = contactService.searchContacts(userId, keyword);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/recommend")
    @Operation(summary = "Recommend contacts for the transfer home screen (no keyword required)")
    public ResponseEntity<RecommendResponseDTO> recommendContacts(
            @RequestParam Long userId,
            @RequestParam(defaultValue = "8") int limit,
            @RequestParam(defaultValue = "default") String scene) {

        return ResponseEntity.ok(contactService.recommendContacts(userId, limit, scene));
    }

    @PostMapping("/transfer-event")
    @Operation(summary = "Record a successful transfer (internal caller only, feeds the recommender)")
    public ResponseEntity<Void> recordTransfer(@RequestBody TransferEventDTO event) {
        contactService.recordTransfer(event.getUserId(), event.getContactId());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/analyze")
    @Operation(summary = "Simulate Elasticsearch analyzer")
    public ResponseEntity<AnalyzeResponseDTO> analyze(
            @RequestParam String text,
            @RequestParam(defaultValue = "pinyin_analyzer") String analyzer) {
        List<String> tokens = contactService.analyze(text, analyzer);
        return ResponseEntity.ok(new AnalyzeResponseDTO(tokens));
    }

    @GetMapping("/suggest")
    @Operation(summary = "Suggest contacts using Elasticsearch completion suggester")
    public ResponseEntity<List<String>> suggestContacts(
            @RequestParam(required = false) Long userId,
            @RequestParam String prefix) {
        List<String> results = contactService.suggestContacts(userId, prefix);
        return ResponseEntity.ok(results);
    }

    @GetMapping("/recent")
    @Operation(summary = "Get recent contact ids for a user")
    public ResponseEntity<Set<Long>> getRecentContacts(@RequestParam Long userId) {
        Set<Long> recentContacts = contactService.getRecentContacts(userId);
        return ResponseEntity.ok(recentContacts);
    }

    @PostMapping("/recent")
    @Operation(summary = "Add to recent contacts manually (for testing)")
    public ResponseEntity<Void> addRecentContact(
            @RequestParam Long userId,
            @RequestParam String contactName) {
        contactService.addRecentContact(userId, contactName);
        return ResponseEntity.ok().build();
    }
}
