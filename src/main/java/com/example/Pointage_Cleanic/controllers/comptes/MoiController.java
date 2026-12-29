package com.example.Pointage_Cleanic.controllers.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.MoiDroitsDto;
import com.example.Pointage_Cleanic.Dto.comptes.TelephoneSecuriteDto;
import com.example.Pointage_Cleanic.Dto.comptes.TelephoneSecuriteRequests;
import com.example.Pointage_Cleanic.services.comptes.MoiService;
import com.example.Pointage_Cleanic.services.comptes.TelephoneSecuriteService;
import com.example.Pointage_Cleanic.Dto.notifications.NotificationDto;
import com.example.Pointage_Cleanic.services.notifications.MesNotificationsService;
import com.example.Pointage_Cleanic.util.PageResponse;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.Map;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Espace du compte connecté (lot 1 / 1g, D9) : ses droits, lus par la barre latérale et
 * {@code module.guard.ts} du front. Le JWT ne porte plus aucun droit.
 */
@Tag(name = "moi")
@RestController
@RequestMapping("/api/moi")
@RequiredArgsConstructor
@PreAuthorize("@droits.connecte()")
public class MoiController {

    private final MoiService moiService;
    private final TelephoneSecuriteService telephoneSecurite;
    private final MesNotificationsService notifications;

    @GetMapping("/droits")
    public MoiDroitsDto droits() {
        return moiService.droits();
    }

    /** Numéro du second facteur du compte connecté (1k), masqué. */
    @Operation(operationId = "lireMonTelephoneSecurite")
    @GetMapping("/telephone-securite")
    public TelephoneSecuriteDto telephoneSecurite() {
        return telephoneSecurite.etat();
    }

    /**
     * Le titulaire change son numéro (1k) : mot de passe exigé ; 202 avec une étape quand un code
     * part au nouveau numéro, 200 sinon (aucun fournisseur SMS). 400 {@code MOT_DE_PASSE_INCORRECT},
     * 423 {@code COMPTE_VERROUILLE}, 409 {@code TELEPHONE_DEJA_UTILISE}.
     */
    @Operation(operationId = "changerMonTelephoneSecurite")
    @PostMapping("/telephone-securite")
    public ResponseEntity<?> changerTelephoneSecurite(@RequestBody TelephoneSecuriteRequests.ChangementTitulaire r) {
        TelephoneSecuriteService.Resultat res = telephoneSecurite.changerParTitulaire(r.motDePasse(), r.telephone());
        return res.etape() != null
                ? ResponseEntity.status(HttpStatus.ACCEPTED).body(res.etape())
                : ResponseEntity.ok(res.enregistre());
    }

    /** Code reçu au nouveau numéro (1k) : 401 {@code CODE_INVALIDE}, {@code CODE_EXPIRE}, {@code DEFI_INVALIDE}. */
    @Operation(operationId = "verifierMonTelephoneSecurite")
    @PostMapping("/telephone-securite/verifier")
    public TelephoneSecuriteDto verifierTelephoneSecurite(@RequestBody TelephoneSecuriteRequests.Verification r) {
        return telephoneSecurite.verifierParTitulaire(r.defi(), r.code());
    }

    // ─── Notifications (1k, D14) ────────────────────────────────────────────────────────────

    /** Notifications du compte connecté, les plus récentes d'abord ({@code size} ≤ 100). */
    @Operation(operationId = "listerMesNotifications")
    @GetMapping("/notifications")
    public PageResponse<NotificationDto> mesNotifications(@RequestParam(defaultValue = "false") boolean nonLues,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return notifications.lister(nonLues, page, size);
    }

    @Operation(operationId = "compterMesNotificationsNonLues")
    @GetMapping("/notifications/non-lues/nombre")
    public Map<String, Long> nombreNonLues() {
        return Map.of("nombre", notifications.nombreNonLues());
    }

    /** 404 si la notification n'est pas celle du compte connecté. */
    @Operation(operationId = "marquerNotificationLue")
    @PostMapping("/notifications/{id}/lue")
    public NotificationDto marquerLue(@PathVariable String id) {
        return notifications.marquerLue(id);
    }

    @Operation(operationId = "marquerToutesNotificationsLues")
    @PostMapping("/notifications/tout-lu")
    public Map<String, Long> toutLu() {
        return Map.of("marquees", notifications.toutLu());
    }
}
