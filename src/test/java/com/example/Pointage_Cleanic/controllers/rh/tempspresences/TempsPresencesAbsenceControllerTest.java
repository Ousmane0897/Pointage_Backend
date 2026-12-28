package com.example.Pointage_Cleanic.controllers.rh.tempspresences;

import com.example.Pointage_Cleanic.Dto.rh.RhAbsenceDto;
import com.example.Pointage_Cleanic.exception.CongeAccesRefuseException;
import com.example.Pointage_Cleanic.exception.GlobalExceptionHandler;
import com.example.Pointage_Cleanic.security.JwtRequestFilter;
import com.example.Pointage_Cleanic.security.JwtUtil;
import com.example.Pointage_Cleanic.services.MyUserDetailsService;
import com.example.Pointage_Cleanic.services.rh.RhAbsenceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TempsPresencesAbsenceController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class TempsPresencesAbsenceControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private RhAbsenceService rhAbsenceService;
    @MockBean private MyUserDetailsService myUserDetailsService;
    @MockBean private JwtUtil jwtUtil;
    @MockBean private JwtRequestFilter jwtRequestFilter;
    @MockBean private com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles protection;

    private RhAbsenceDto dto(String id) {
        return RhAbsenceDto.builder().id(id).employeId("emp-1").motif("Maladie").build();
    }

    @Test
    void search_renvoie_pageresponse() throws Exception {
        when(rhAbsenceService.search(any(), any(), any(), any(), any(), any(), any(), eq(0), eq(20)))
                .thenReturn(new PageImpl<>(List.of(dto("abs-1")), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/temps-presences/absences?page=0&size=20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("abs-1"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void create_multipart_sans_fichier() throws Exception {
        when(rhAbsenceService.create(any(RhAbsenceDto.class))).thenReturn(dto("abs-new"));

        MockMultipartFile absence = new MockMultipartFile(
                "absence", "", "application/json",
                objectMapper.writeValueAsString(dto(null)).getBytes());

        mockMvc.perform(multipart("/api/temps-presences/absences").file(absence))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("abs-new"));

        verify(rhAbsenceService, never()).uploadJustificatif(any(), any());
    }

    @Test
    void create_multipart_avec_fichier_appelle_upload() throws Exception {
        when(rhAbsenceService.create(any(RhAbsenceDto.class))).thenReturn(dto("abs-new"));
        when(rhAbsenceService.uploadJustificatif(eq("abs-new"), any())).thenReturn(dto("abs-new"));

        MockMultipartFile absence = new MockMultipartFile(
                "absence", "", "application/json",
                objectMapper.writeValueAsString(dto(null)).getBytes());
        MockMultipartFile fichier = new MockMultipartFile(
                "fichier", "doc.pdf", "application/pdf", "pdf-content".getBytes());

        mockMvc.perform(multipart("/api/temps-presences/absences").file(absence).file(fichier))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("abs-new"));

        verify(rhAbsenceService).uploadJustificatif(eq("abs-new"), any());
    }

    @Test
    void delete_ok() throws Exception {
        mockMvc.perform(delete("/api/temps-presences/absences/abs-1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void getByEmployeId_renvoie_liste() throws Exception {
        when(rhAbsenceService.getByEmployeId("emp-1")).thenReturn(List.of(dto("abs-1")));

        mockMvc.perform(get("/api/temps-presences/absences/employe/emp-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("abs-1"));
    }

    @Test
    void downloadJustificatif_renvoie_fichier() throws Exception {
        when(rhAbsenceService.getById("abs-1")).thenReturn(dto("abs-1"));
        when(rhAbsenceService.contenuJustificatif("abs-1")).thenReturn(java.util.Optional.of(
                new com.example.Pointage_Cleanic.services.fichiers.FichierService.Contenu(null,
                        new java.io.ByteArrayInputStream("pdf-bytes".getBytes()), 9)));

        mockMvc.perform(get("/api/temps-presences/absences/abs-1/justificatif"))
                .andExpect(status().isOk())
                .andExpect(content().bytes("pdf-bytes".getBytes()));
    }

    // ─── Périmètre de visibilité ──────────────────────────────────────────────

    @Test
    void consulter_une_declaration_hors_perimetre_renvoie_403() throws Exception {
        when(rhAbsenceService.getById("abs-1"))
                .thenThrow(new CongeAccesRefuseException("Consultation non autorisée"));

        mockMvc.perform(get("/api/temps-presences/absences/abs-1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("CONGE_ACCES_REFUSE"));
    }

    @Test
    void lister_les_declarations_d_un_tiers_renvoie_403() throws Exception {
        when(rhAbsenceService.getByEmployeId("emp-tiers"))
                .thenThrow(new CongeAccesRefuseException("Consultation non autorisée"));

        mockMvc.perform(get("/api/temps-presences/absences/employe/emp-tiers"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("CONGE_ACCES_REFUSE"));
    }
}
