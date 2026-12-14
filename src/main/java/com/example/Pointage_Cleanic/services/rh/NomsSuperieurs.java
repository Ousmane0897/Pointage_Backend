package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Nom du supérieur hiérarchique, résolu à la lecture (1d-2, catégorie C).
 * <p>
 * La fiche ne garde que {@code superieurHierarchiqueId} : le nom est lu dans la fiche du supérieur,
 * si bien qu'un renommage se voit partout. Les listes passent par {@link #noms(Collection)} : une
 * seule requête pour toute la liste. Exception voulue : une demande de congé garde l'instantané
 * figé à son dépôt ({@code DemandeConge.superieurHierarchiqueNom}).
 * <p>
 * Contrôle à l'écriture : {@link #verifier(String, String)} refuse (400) un id qui ne désigne aucune
 * fiche ou qui désigne la fiche elle-même.
 */
@Service
@RequiredArgsConstructor
public class NomsSuperieurs {

    private final DossierEmployeRepository dossierEmployeRepository;

    /** Nom du supérieur désigné par cet id, ou {@code null} (id vide, fiche disparue). */
    public String nom(String superieurId) {
        if (estVide(superieurId)) {
            return null;
        }
        return dossierEmployeRepository.findById(superieurId).map(NomsSuperieurs::nomComplet).orElse(null);
    }

    /** Noms des supérieurs désignés par ces ids, en une seule requête, indexés par id. */
    public Map<String, String> noms(Collection<String> superieurIds) {
        var ids = superieurIds.stream().filter(id -> !estVide(id)).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<String, String> m = new HashMap<>();
        StreamSupport.stream(dossierEmployeRepository.findAllById(ids).spliterator(), false)
                .forEach(f -> m.put(f.getId(), nomComplet(f)));
        return m;
    }

    /** Noms des supérieurs des fiches données, en une seule requête. */
    public Map<String, String> nomsDesSuperieursDe(Collection<DossierEmploye> fiches) {
        return noms(fiches.stream().map(DossierEmploye::getSuperieurHierarchiqueId)
                .filter(Objects::nonNull).toList());
    }

    /**
     * 400 si {@code superieurId} ne désigne aucune fiche ou désigne la fiche {@code ficheId} elle-même.
     * Un id vide (pas de supérieur) est accepté.
     */
    public void verifier(String superieurId, String ficheId) {
        if (estVide(superieurId)) {
            return;
        }
        if (superieurId.equals(ficheId)) {
            throw new IllegalArgumentException("Une fiche ne peut pas être son propre supérieur hiérarchique.");
        }
        if (!dossierEmployeRepository.existsById(superieurId)) {
            throw new IllegalArgumentException("Supérieur hiérarchique introuvable : aucune fiche du Personnel "
                    + "ne correspond à l'identifiant " + superieurId + ".");
        }
    }

    /** « Prénom Nom », comme l'ancienne valeur stockée ; {@code null} si les deux sont vides. */
    public static String nomComplet(DossierEmploye f) {
        String prenom = f.getPrenom() == null ? "" : f.getPrenom().trim();
        String nom = f.getNom() == null ? "" : f.getNom().trim();
        String complet = (prenom + " " + nom).trim();
        return complet.isEmpty() ? null : complet;
    }

    private static boolean estVide(String id) {
        return id == null || id.isBlank();
    }
}
