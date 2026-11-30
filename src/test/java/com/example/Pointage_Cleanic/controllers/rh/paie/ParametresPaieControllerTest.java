package com.example.Pointage_Cleanic.controllers.rh.paie;

import com.example.Pointage_Cleanic.Dto.rh.ParametresPaieDto;
import com.example.Pointage_Cleanic.security.JwtRequestFilter;
import com.example.Pointage_Cleanic.security.JwtUtil;
import com.example.Pointage_Cleanic.services.MyUserDetailsService;
import com.example.Pointage_Cleanic.services.rh.ParametresPaieService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParametresPaieController.class)
@AutoConfigureMockMvc(addFilters = false)
class ParametresPaieControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private ParametresPaieService parametresPaieService;
    @MockBean private MyUserDetailsService myUserDetailsService;
    @MockBean private JwtUtil jwtUtil;
    @MockBean private JwtRequestFilter jwtRequestFilter;

    private ParametresPaieDto build() {
        ParametresPaieDto dto = new ParametresPaieDto();
        dto.setId("p-1");
        dto.setTauxIpresGeneralSalarie(0.056);
        dto.setPlafondIpresGeneral(432_000L);
        dto.setMontantTrimfMensuel(900L);
        return dto;
    }

    @Test
    void get_ok() throws Exception {
        when(parametresPaieService.get(java.time.LocalDate.of(2026, 3, 1))).thenReturn(build());

        mockMvc.perform(get("/api/paie/parametres").param("date", "2026-03-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("p-1"))
                .andExpect(jsonPath("$.tauxIpresGeneralSalarie").value(0.056))
                .andExpect(jsonPath("$.montantTrimfMensuel").value(900));
    }

    @Test
    void programmer_ok() throws Exception {
        when(parametresPaieService.programmer(any(ParametresPaieDto.class), eq(java.time.LocalDate.of(2099, 1, 1)),
                eq("Nouveau taux légal 2099"))).thenReturn(build());

        mockMvc.perform(put("/api/paie/parametres")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "valeurs", build(), "dateEffet", "2099-01-01", "motif", "Nouveau taux légal 2099"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("p-1"));
    }
}