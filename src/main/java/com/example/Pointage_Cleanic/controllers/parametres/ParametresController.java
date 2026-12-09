package com.example.Pointage_Cleanic.controllers.parametres;

import com.example.Pointage_Cleanic.Dto.parametres.DefinitionParametreDto;
import com.example.Pointage_Cleanic.Dto.parametres.MotifRequest;
import com.example.Pointage_Cleanic.Dto.parametres.ProgrammationParametreRequest;
import com.example.Pointage_Cleanic.Dto.parametres.VersionParametreDto;
import com.example.Pointage_Cleanic.security.DroitsExpr;
import com.example.Pointage_Cleanic.services.parametres.CatalogueParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Paramètres datés (lot 1 / 1c, D7), consommés par l'écran « Seuils et listes » et par les écrans
 * qui lisent un seuil.
 *
 * <ul>
 *   <li>lecture du catalogue et des valeurs d'un module : comptes ayant un droit du module
 *       ({@code entreprise} : tout compte actif) ;</li>
 *   <li>historique, programmation et annulation : super-admin, en attendant le droit
 *       {@code parametres.seuils} de 1g ({@link DroitsExpr#PARAMETRES_SAISIE}).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/parametres")
@RequiredArgsConstructor
public class ParametresController {

    private final ParametreService service;
    private final CatalogueParametres catalogue;

    @GetMapping("/catalogue")
    @PreAuthorize("@droits.peutLireParametres(#module)")
    public List<DefinitionParametreDto> catalogue(@RequestParam String module) {
        return catalogue.duModule(module).stream().map(DefinitionParametreDto::de).toList();
    }

    /** Valeurs en vigueur à {@code date} (aujourd'hui par défaut), par clé. */
    @GetMapping("/valeurs")
    @PreAuthorize("@droits.peutLireParametres(#module)")
    public Map<String, Object> valeurs(@RequestParam String module,
                                       @RequestParam(required = false)
                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.valeursDuModule(module, date != null ? date : service.aujourdhui());
    }

    @GetMapping("/{cle}/versions")
    @PreAuthorize(DroitsExpr.PARAMETRES_SAISIE)
    public List<VersionParametreDto> versions(@PathVariable String cle) {
        return service.versions(cle);
    }

    @PostMapping("/{cle}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DroitsExpr.PARAMETRES_SAISIE)
    public VersionParametreDto programmer(@PathVariable String cle,
                                          @Valid @RequestBody ProgrammationParametreRequest requete) {
        return service.programmer(cle, requete.valeur(), requete.dateEffet(), requete.motif());
    }

    @PostMapping("/versions/{id}/annuler")
    @PreAuthorize(DroitsExpr.PARAMETRES_DECISION)
    public VersionParametreDto annuler(@PathVariable String id, @RequestBody(required = false) MotifRequest requete) {
        return service.annuler(id, requete == null ? null : requete.motif());
    }
}
