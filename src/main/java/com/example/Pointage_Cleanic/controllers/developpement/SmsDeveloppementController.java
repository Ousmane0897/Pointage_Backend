package com.example.Pointage_Cleanic.controllers.developpement;

import com.example.Pointage_Cleanic.services.sms.FournisseurSmsFactice;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * SMS « envoyés » par le faux fournisseur (lot 1 / 1k, D11) : écran de développement et parcours
 * e2e (lecture du code du second facteur). <b>Jamais en prod</b> : absent du profil {@code prod} et
 * seulement quand le faux fournisseur est actif ; droit {@code parametres.journaux} en lecture.
 * Les messages ne viennent que de la mémoire du faux fournisseur, jamais de la base.
 */
@Tag(name = "developpement")
@RestController
@RequestMapping("/api/developpement/sms")
@RequiredArgsConstructor
@Profile("!prod")
@ConditionalOnProperty(name = "sms.fournisseur", havingValue = FournisseurSmsFactice.NOM, matchIfMissing = true)
@PreAuthorize("@droits.peut('parametres.journaux', 'LECTURE')")
public class SmsDeveloppementController {

    private final FournisseurSmsFactice factice;

    /** Message du faux fournisseur, du plus récent au plus ancien. */
    public record SmsDeveloppementDto(String id, Instant le, String numero, String message) {
    }

    @GetMapping
    @Operation(operationId = "listerSmsDeveloppement")
    public List<SmsDeveloppementDto> lister(@RequestParam(required = false) String numero) {
        return factice.messages().stream()
                .filter(m -> numero == null || numero.isBlank() || m.numero().equals(numero.trim()))
                .map(m -> new SmsDeveloppementDto(m.id(), m.le(), m.numero(), m.message()))
                .toList();
    }
}
