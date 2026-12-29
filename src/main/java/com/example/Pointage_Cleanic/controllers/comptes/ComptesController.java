package com.example.Pointage_Cleanic.controllers.comptes;

import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.comptes.CompteDto;
import com.example.Pointage_Cleanic.Dto.comptes.CreationCompteRequest;
import com.example.Pointage_Cleanic.Dto.comptes.ModificationCompteRequest;
import com.example.Pointage_Cleanic.Dto.comptes.MotDePasseRequest;
import com.example.Pointage_Cleanic.Dto.comptes.MotifRequest;
import com.example.Pointage_Cleanic.Dto.comptes.ReferenceDto;
import com.example.Pointage_Cleanic.Dto.comptes.TelephoneSecuriteRequests;
import com.example.Pointage_Cleanic.services.comptes.GestionComptesService;
import com.example.Pointage_Cleanic.services.comptes.ReferencesComptesService;
import com.example.Pointage_Cleanic.services.comptes.TelephoneSecuriteService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Paramètres et accès › Utilisateurs (lot 1 / 1g, D9, CDC §13.1). Remplace {@code /api/superadmin}.
 * Droit {@code parametres.utilisateurs} (profil ADMIN). Pas de suppression : un compte se
 * désactive. Garde-fous : voir {@link GestionComptesService}.
 */
@Tag(name = "comptes")
@RestController
@RequestMapping("/api/parametres/comptes")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('parametres.utilisateurs')")
public class ComptesController {

    private final GestionComptesService service;
    private final ReferencesComptesService references;
    private final TelephoneSecuriteService telephoneSecurite;

    @Operation(operationId = "listerComptes")
    @GetMapping
    public List<CompteDto> lister() {
        return service.lister();
    }

    @Operation(operationId = "lireCompte")
    @GetMapping("/{id}")
    public CompteDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    /** Fiches du Personnel qui n'ont pas encore de compte (création d'un compte INTERNE). */
    @Operation(operationId = "fichesSansCompte")
    @GetMapping("/fiches-sans-compte")
    public List<ReferenceDto> fichesSansCompte(@RequestParam(required = false) String q) {
        return references.fichesSansCompte(q);
    }

    /** Sites, pour régler le périmètre d'un compte (vide = tous les sites). */
    @Operation(operationId = "sitesDesComptes")
    @GetMapping("/sites")
    public List<ReferenceDto> sites() {
        return references.sites();
    }

    @Operation(operationId = "creerCompte")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CompteDto creer(@Valid @RequestBody CreationCompteRequest requete) {
        return service.creer(requete);
    }

    @Operation(operationId = "modifierCompte")
    @PutMapping("/{id}")
    public CompteDto modifier(@PathVariable String id, @RequestBody ModificationCompteRequest requete) {
        return service.modifier(id, requete);
    }

    @PreAuthorize("@droits.peut('parametres.utilisateurs', 'SAISIE')")
    @Operation(operationId = "desactiverCompte")
    @PostMapping("/{id}/desactiver")
    public CompteDto desactiver(@PathVariable String id, @Valid @RequestBody MotifRequest requete) {
        return service.desactiver(id, requete.motif().trim());
    }

    @PreAuthorize("@droits.peut('parametres.utilisateurs', 'SAISIE')")
    @Operation(operationId = "reactiverCompte")
    @PostMapping("/{id}/reactiver")
    public CompteDto reactiver(@PathVariable String id) {
        return service.reactiver(id);
    }

    @PreAuthorize("@droits.peut('parametres.utilisateurs', 'SAISIE')")
    @Operation(operationId = "reinitialiserMotDePasse")
    @PostMapping("/{id}/reinitialiser-mot-de-passe")
    public CompteDto reinitialiserMotDePasse(@PathVariable String id, @Valid @RequestBody MotDePasseRequest requete) {
        return service.reinitialiserMotDePasse(id, requete.motDePasse());
    }

    /**
     * Numéro du second facteur d'un autre compte (1k), {@code telephone} vide = retrait, motif ≥ 10.
     * La lecture des comptes suffit pour atteindre la route ; le service la réserve à un compte
     * DIRECTION (403 {@code RESERVE_DIRECTION}), jamais pour soi (403 {@code AUTO_MODIFICATION}).
     */
    @PreAuthorize("@droits.peut('parametres.utilisateurs', 'LECTURE')")
    @Operation(operationId = "changerTelephoneSecuriteCompte")
    @PostMapping("/{id}/telephone-securite")
    public CompteDto changerTelephoneSecurite(@PathVariable String id,
                                             @RequestBody TelephoneSecuriteRequests.ChangementDirection requete) {
        telephoneSecurite.changerParDirection(id, requete.telephone(), requete.motif());
        return service.lire(id);
    }
}
