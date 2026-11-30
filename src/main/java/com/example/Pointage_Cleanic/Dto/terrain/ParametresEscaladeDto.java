package com.example.Pointage_Cleanic.Dto.terrain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Paramètres d'escalade des alertes Terrain, datés depuis le lot 1 / 1c (D7).
 *
 * <p>Délais en {@code Integer} (et non {@code int}) : au {@code PUT}, un délai absent ne change
 * pas, au lieu d'être écrit à 0. {@code dateEffet} et {@code motif} portent la nouvelle version ;
 * en lecture, {@code prochaineDateEffet} annonce une valeur déjà programmée.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ParametresEscaladeDto {

    private String id;

    private Integer delaiRetardMinutes;
    private Integer delaiAbsenceMinutes;
    private Integer delaiEscaladeNiveau1Minutes;
    private Integer delaiEscaladeNiveau2Minutes;

    private List<String> superviseursIds;
    private List<String> responsablesOperationnelsIds;
    private List<String> directionGeneraleIds;

    private LocalDateTime updatedAt;
    private String updatedBy;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEffet;
    private String motif;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate prochaineDateEffet;
}
