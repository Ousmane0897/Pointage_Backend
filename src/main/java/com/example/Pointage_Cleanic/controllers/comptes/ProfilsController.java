package com.example.Pointage_Cleanic.controllers.comptes;

import io.swagger.v3.oas.annotations.Operation;
import com.example.Pointage_Cleanic.Dto.comptes.CatalogueDroitsDto;
import com.example.Pointage_Cleanic.Dto.comptes.ProfilDto;
import com.example.Pointage_Cleanic.Dto.comptes.ProfilRequest;
import com.example.Pointage_Cleanic.services.comptes.GestionProfilsService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Paramètres et accès › Profils et droits (lot 1 / 1g, D9, CDC §13.1). Droit
 * {@code parametres.profils} ; la liste et le catalogue sont aussi lus par l'écran Comptes
 * ({@code parametres.utilisateurs}). Pas de suppression : un profil se désactive.
 */
@Tag(name = "profils")
@RestController
@RequestMapping("/api/parametres/profils")
@RequiredArgsConstructor
@PreAuthorize("@droits.peut('parametres.profils')")
public class ProfilsController {

    private final GestionProfilsService service;

    @PreAuthorize("@droits.peutUnParmi('parametres.profils', 'parametres.utilisateurs')")
    @Operation(operationId = "listerProfils")
    @GetMapping
    public List<ProfilDto> lister() {
        return service.lister();
    }

    @PreAuthorize("@droits.peutUnParmi('parametres.profils', 'parametres.utilisateurs')")
    @Operation(operationId = "catalogueDroits")
    @GetMapping("/catalogue")
    public CatalogueDroitsDto catalogue() {
        return service.catalogue();
    }

    @Operation(operationId = "lireProfil")
    @GetMapping("/{id}")
    public ProfilDto lire(@PathVariable String id) {
        return service.lire(id);
    }

    @Operation(operationId = "creerProfil")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProfilDto creer(@Valid @RequestBody ProfilRequest requete) {
        return service.creer(requete);
    }

    @Operation(operationId = "modifierProfil")
    @PutMapping("/{id}")
    public ProfilDto modifier(@PathVariable String id, @Valid @RequestBody ProfilRequest requete) {
        return service.modifier(id, requete);
    }

    @PreAuthorize("@droits.peut('parametres.profils', 'SAISIE')")
    @Operation(operationId = "desactiverProfil")
    @PostMapping("/{id}/desactiver")
    public ProfilDto desactiver(@PathVariable String id) {
        return service.changerEtat(id, false);
    }

    @PreAuthorize("@droits.peut('parametres.profils', 'SAISIE')")
    @Operation(operationId = "reactiverProfil")
    @PostMapping("/{id}/reactiver")
    public ProfilDto reactiver(@PathVariable String id) {
        return service.changerEtat(id, true);
    }
}
