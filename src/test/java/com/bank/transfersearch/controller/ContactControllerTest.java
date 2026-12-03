package com.bank.transfersearch.controller;

import com.bank.transfersearch.dto.ContactDTO;
import com.bank.transfersearch.dto.RecommendContactDTO;
import com.bank.transfersearch.dto.RecommendResponseDTO;
import com.bank.transfersearch.dto.RecommendSource;
import com.bank.transfersearch.dto.SearchResponseDTO;
import com.bank.transfersearch.dto.TransferEventDTO;
import com.bank.transfersearch.exception.ContactNotFoundException;
import com.bank.transfersearch.exception.InvalidContactException;
import com.bank.transfersearch.service.ContactService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ContactController.class)
public class ContactControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ContactService contactService;

    @Autowired
    private ObjectMapper objectMapper;

    private ContactDTO sampleContactDTO;

    @BeforeEach
    void setUp() {
        sampleContactDTO = new ContactDTO();
        sampleContactDTO.setId(1001L);
        sampleContactDTO.setUserId(1L);
        sampleContactDTO.setContactName("Test User");
        sampleContactDTO.setContactPinyin("TestUser");
        sampleContactDTO.setContactInitial("T");
        sampleContactDTO.setBankName("Test Bank");
        sampleContactDTO.setAccountNo("123456789");
        sampleContactDTO.setPhone("13800000000");
        sampleContactDTO.setCreateTime(LocalDateTime.now());
    }

    @Test
    void addContact_ShouldReturnSavedContact() throws Exception {
        when(contactService.addContact(any(ContactDTO.class))).thenReturn(sampleContactDTO);

        mockMvc.perform(post("/contacts")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(sampleContactDTO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactName").value("Test User"))
                .andExpect(jsonPath("$.accountNo").value("123456789"));
    }

    @Test
    void searchContacts_ShouldReturnListOfContacts() throws Exception {
        SearchResponseDTO response = new SearchResponseDTO();
        response.setResults(Arrays.asList(sampleContactDTO));

        when(contactService.searchContacts(eq(1L), eq("Test"))).thenReturn(response);

        mockMvc.perform(get("/contacts/search")
                .param("userId", "1")
                .param("keyword", "Test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].contactName").value("Test User"))
                .andExpect(jsonPath("$.results.length()").value(1));
    }

    @Test
    void recommendContacts_ShouldReturnRecommendations() throws Exception {
        RecommendContactDTO item = new RecommendContactDTO();
        item.setId(1001L);
        item.setContactName("Test User");
        item.setMaskedAccountNo("****2222");
        item.setRecommendReason("最近转账");
        item.setLastTransferTime(LocalDateTime.now());
        item.setScore(0.93);

        RecommendResponseDTO response = new RecommendResponseDTO();
        response.setItems(List.of(item));
        response.setSource(RecommendSource.BEHAVIOR);
        response.setTook(12L);

        when(contactService.recommendContacts(eq(1L), eq(8), eq("default"))).thenReturn(response);

        mockMvc.perform(get("/contacts/recommend").param("userId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("BEHAVIOR"))
                .andExpect(jsonPath("$.items[0].contactName").value("Test User"))
                .andExpect(jsonPath("$.items[0].maskedAccountNo").value("****2222"))
                .andExpect(jsonPath("$.items[0].recommendReason").value("最近转账"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void recommendContacts_ShouldForwardLimitAndScene() throws Exception {
        RecommendResponseDTO response = new RecommendResponseDTO();
        response.setItems(List.of());
        response.setSource(RecommendSource.EMPTY);
        when(contactService.recommendContacts(eq(1L), eq(5), eq("collect"))).thenReturn(response);

        mockMvc.perform(get("/contacts/recommend")
                .param("userId", "1")
                .param("limit", "5")
                .param("scene", "collect"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("EMPTY"));
    }

    @Test
    void recordTransfer_ShouldReturnOk() throws Exception {
        TransferEventDTO event = new TransferEventDTO();
        event.setUserId(1L);
        event.setContactId(1001L);

        mockMvc.perform(post("/contacts/transfer-event")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(event)))
                .andExpect(status().isOk());

        verify(contactService).recordTransfer(1L, 1001L);
    }

    @Test
    void suggestContacts_ShouldReturnListOfSuggestions() throws Exception {
        List<String> suggestions = Arrays.asList("Test User", "Test User 2");
        when(contactService.suggestContacts(eq(1L), eq("Te"))).thenReturn(suggestions);

        mockMvc.perform(get("/contacts/suggest")
                .param("userId", "1")
                .param("prefix", "Te"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("Test User"))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void getRecentContacts_ShouldReturnSetOfRecentContactIds() throws Exception {
        Set<Long> recentContacts = new HashSet<>(Arrays.asList(1001L, 1002L));
        when(contactService.getRecentContacts(eq(1L))).thenReturn(recentContacts);

        mockMvc.perform(get("/contacts/recent")
                .param("userId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void addRecentContact_ShouldReturnOk() throws Exception {
        doNothing().when(contactService).addRecentContact(eq(1L), eq("Test User"));

        mockMvc.perform(post("/contacts/recent")
                .param("userId", "1")
                .param("contactName", "Test User"))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- update / delete

    @Test
    void updateContact_ShouldReturnUpdatedContact() throws Exception {
        ContactDTO updated = new ContactDTO();
        updated.setId(1001L);
        updated.setUserId(1L);
        updated.setContactName("李四");
        updated.setContactPinyin("lisi");
        updated.setContactInitial("ls");
        updated.setAccountNo("6222021001113333");

        when(contactService.updateContact(eq(1001L), any(ContactDTO.class))).thenReturn(updated);

        mockMvc.perform(put("/contacts/1001")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactName").value("李四"))
                .andExpect(jsonPath("$.contactPinyin").value("lisi"))
                .andExpect(jsonPath("$.accountNo").value("6222021001113333"));

        verify(contactService).updateContact(eq(1001L), any(ContactDTO.class));
    }

    @Test
    void updateContact_ShouldReturn400WhenFieldsInvalid() throws Exception {
        when(contactService.updateContact(eq(1001L), any(ContactDTO.class)))
                .thenThrow(new InvalidContactException("contactName is required"));

        mockMvc.perform(put("/contacts/1001")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(sampleContactDTO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.message").value("contactName is required"));
    }

    @Test
    void deleteContact_ShouldReturn204() throws Exception {
        doNothing().when(contactService).deleteContact(1001L, 1L);

        mockMvc.perform(delete("/contacts/1001").param("userId", "1"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(contactService).deleteContact(1001L, 1L);
    }

    @Test
    void deleteContact_ShouldReturn404WhenMissing() throws Exception {
        doThrow(new ContactNotFoundException(1001L)).when(contactService).deleteContact(1001L, 1L);

        mockMvc.perform(delete("/contacts/1001").param("userId", "1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONTACT_NOT_FOUND"));
    }

    @Test
    void deleteContact_ShouldReturn404ForCrossUser() throws Exception {
        doThrow(new ContactNotFoundException(1001L)).when(contactService).deleteContact(1001L, 2L);

        mockMvc.perform(delete("/contacts/1001").param("userId", "2"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONTACT_NOT_FOUND"));
    }
}
