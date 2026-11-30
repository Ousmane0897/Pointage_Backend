package com.example.Pointage_Cleanic.controllers.rh.paie;

import com.example.Pointage_Cleanic.Dto.rh.ParametresPaieDto;
import com.example.Pointage_Cleanic.Dto.rh.ProgrammationParametresPaieRequest;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.rh.ParametresPaieService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Paramètres de paie, datés depuis le lot 1 / 1c (D7).
 * <ul>
 *   <li>{@code GET ?date=} : valeurs en vigueur à cette date (aujourd'hui par défaut) ;</li>
 *   <li>{@code PUT} : nouvelle version {@code {valeurs, dateEffet, motif}} au 1er d'un mois (le mois
 *       en cours seulement si aucun bulletin du mois n'est validé), réservée au super-admin en
 *       attendant le droit {@code parametres.seuils} (1g). L'auteur vient du jeton.</li>
 * </ul>
 */
@PreAuthorize("@droits.peut('rh.calculBulletin')")
@RestController
@RequestMapping("/api/paie/parametres")
@RequiredArgsConstructor
public class ParametresPaieController {

    private final ParametresPaieService parametresPaieService;

    @PreAuthorize("@droits.peutUnParmi('rh.grilleSalariale', 'rh.calculBulletin', 'rh.declarations')")
    @GetMapping
    public ResponseEntity<ParametresPaieDto> get(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(parametresPaieService.get(date));
    }

    @PreAuthorize(DroitsExpr.PARAMETRES_SAISIE)
    @PutMapping
    public ResponseEntity<ParametresPaieDto> programmer(@Valid @RequestBody ProgrammationParametresPaieRequest requete) {
        return ResponseEntity.ok(parametresPaieService.programmer(requete.valeurs(), requete.dateEffet(), requete.motif()));
    }
}
