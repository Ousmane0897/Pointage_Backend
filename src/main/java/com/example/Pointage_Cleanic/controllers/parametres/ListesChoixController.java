package com.example.Pointage_Cleanic.controllers.parametres;

import com.example.Pointage_Cleanic.Dto.parametres.ClotureElementRequest;
import com.example.Pointage_Cleanic.Dto.parametres.ElementListeDto;
import com.example.Pointage_Cleanic.Dto.parametres.ElementListeRequest;
import com.example.Pointage_Cleanic.Dto.parametres.ListeChoixDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.parametres.ListeChoixService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.util.List;

/**
 * Listes de choix (lot 1 / 1c, D7). Lecture : comptes ayant un droit du module de la liste
 * ({@code entreprise} : tout compte actif). Écriture : super-admin, en attendant le droit
 * {@code parametres.seuils} de 1g. Pas de suppression : un élément se clôture.
 */
@RestController
@RequestMapping("/api/listes-choix")
@RequiredArgsConstructor
public class ListesChoixController {

    private final ListeChoixService service;

    /** Listes d'un module avec tous leurs éléments. */
    @GetMapping
    @PreAuthorize("@droits.peutLireParametres(#module)")
    public List<ListeChoixDto> duModule(@RequestParam String module) {
        return service.listesDuModule(module);
    }

    /** Une liste ; avec {@code date}, seulement les éléments proposés ce jour-là. */
    @GetMapping("/{liste}")
    @PreAuthorize("@droits.peutLireParametres(@catalogueListes.module(#liste))")
    public ListeChoixDto liste(@PathVariable String liste,
                               @RequestParam(required = false)
                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.liste(liste, date);
    }

    @PostMapping("/{liste}/elements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DroitsExpr.PARAMETRES_SAISIE)
    public ElementListeDto ajouter(@PathVariable String liste, @Valid @RequestBody ElementListeRequest requete) {
        return service.ajouter(liste, requete);
    }

    @PutMapping("/elements/{id}")
    @PreAuthorize(DroitsExpr.PARAMETRES_SAISIE)
    public ElementListeDto modifier(@PathVariable String id, @Valid @RequestBody ElementListeRequest requete) {
        return service.modifier(id, requete);
    }

    @PostMapping("/elements/{id}/cloturer")
    @PreAuthorize(DroitsExpr.PARAMETRES_DECISION)
    public ElementListeDto cloturer(@PathVariable String id, @RequestBody(required = false) ClotureElementRequest requete) {
        return service.cloturer(id, requete == null ? null : requete.dateFin(), requete == null ? null : requete.motif());
    }
}
