package com.example.Pointage_Cleanic.Dto.productionchimie;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ParametresProductionChimieDto {

    private String id;

    /** Tolérance de contrôle du total (± %). */
    @PositiveOrZero
    private Double toleranceTotalPct;

    private LocalDateTime updatedAt;
    private String updatedBy;

    // --- Paramètres datés (lot 1 / 1c, D7) ---
    /** En lecture : date de la valeur ; au PUT : date d'effet de la nouvelle version (aujourd'hui au plus tôt). */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEffet;
    /** Au PUT : motif obligatoire (10 caractères au moins). */
    private String motif;
    /** En lecture : prochaine date d'effet programmée, ou null. */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate prochaineDateEffet;
}
