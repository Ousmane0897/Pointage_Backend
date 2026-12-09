package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.ReferenceDto;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Listes réduites pour l'écran Comptes (lot 1 / 1g) : l'administrateur (profil ADMIN) n'a aucun
 * droit RH ni Terrain, il lit seulement l'identité des fiches sans compte et le nom des sites.
 */
@Service
@RequiredArgsConstructor
public class ReferencesComptesService {

    private final DossierEmployeRepository dossierEmployeRepository;
    private final CompteRepository compteRepository;
    private final SiteClientRepository siteClientRepository;

    /** Fiches du Personnel non sorties, sans compte ; filtre {@code q} sur nom, prénom, matricule. */
    public List<ReferenceDto> fichesSansCompte(String q) {
        Set<String> avecCompte = compteRepository.findAll().stream()
                .map(Compte::getEmployeId).filter(Objects::nonNull).collect(Collectors.toSet());
        String filtre = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        return dossierEmployeRepository.findAll().stream()
                .filter(d -> !avecCompte.contains(d.getId()))
                .filter(d -> d.getStatut() != StatutDossierEmploye.SORTI)
                .filter(d -> filtre.isEmpty() || texte(d).contains(filtre))
                .sorted(Comparator.comparing(d -> texte(d)))
                .limit(200)
                .map(d -> new ReferenceDto(d.getId(), d.getMatricule(),
                        ((d.getPrenom() == null ? "" : d.getPrenom()) + " " + (d.getNom() == null ? "" : d.getNom())).trim(),
                        d.getEmail(), d.getPoste()))
                .toList();
    }

    public List<ReferenceDto> sites() {
        return siteClientRepository.findAll().stream()
                .sorted(Comparator.comparing(s -> s.getNom() == null ? "" : s.getNom()))
                .map(s -> new ReferenceDto(s.getId(), s.getCode(), s.getNom(), null, null))
                .toList();
    }

    private static String texte(DossierEmploye d) {
        return ((d.getNom() == null ? "" : d.getNom()) + " " + (d.getPrenom() == null ? "" : d.getPrenom()) + " "
                + (d.getMatricule() == null ? "" : d.getMatricule())).toLowerCase(Locale.ROOT);
    }
}
