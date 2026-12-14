package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Droits effectifs d'un compte (lot 1 / 1g, D9) : cumul de ses profils <b>actifs</b>, au maximum
 * par sous-rubrique ; union des droits sensibles ; périmètre du compte.
 *
 * <p>Relus en base, avec un cache de 30 s par compte (D9) invalidé à chaque modification d'un
 * compte ou d'un profil ({@link #invalider(String)}, {@link #invaliderTout()}).
 *
 * <p>Un compte est <b>actif</b> s'il n'est pas désactivé, si sa date de fin (compte EXTERNE) n'est
 * pas dépassée et si sa désactivation programmée (sortie d'un employé) n'est pas atteinte.
 */
@Service
@RequiredArgsConstructor
public class ServiceDroits {

    /** Durée du cache des droits par compte (D9 : 30 s) ; 0 dans les tests. */
    @org.springframework.beans.factory.annotation.Value("${securite.droits.cache-secondes:30}")
    long cacheSecondes = 30;

    private final CompteRepository compteRepository;
    private final ProfilRepository profilRepository;
    private final Clock clock;
    private final IdentiteComptes identiteComptes;

    private final Map<String, EntreeCache> cache = new ConcurrentHashMap<>();

    public record DroitsEffectifs(
            String compteId,
            String email,
            TypeCompte type,
            String employeId,
            String nomComplet,
            boolean actif,
            boolean mustChangePassword,
            Map<String, NiveauDroit> niveaux,
            Set<DroitSensible> sensibles,
            List<String> profils,
            List<String> siteIds) {

        public NiveauDroit niveau(String cle) {
            return niveaux.getOrDefault(cle, NiveauDroit.AUCUN);
        }

        public boolean a(String cle, NiveauDroit requis) {
            return actif && niveau(cle).auMoins(requis) && niveau(cle) != NiveauDroit.AUCUN;
        }

        /** Au moins une sous-rubrique du module au niveau requis. */
        public boolean aDansLeModule(String module, NiveauDroit requis) {
            if (!actif) {
                return false;
            }
            String prefixe = module + ".";
            return niveaux.entrySet().stream().anyMatch(e -> (e.getKey().startsWith(prefixe) || e.getKey().equals(module))
                    && e.getValue() != NiveauDroit.AUCUN && e.getValue().auMoins(requis));
        }

        public boolean sensible(DroitSensible d) {
            return actif && sensibles.contains(d);
        }

        public boolean aLeProfil(String code) {
            return actif && profils.contains(code);
        }

        /** Périmètre vide = tous les sites (C6). */
        public boolean dansPerimetre(String siteId) {
            return actif && (siteIds.isEmpty() || (siteId != null && siteIds.contains(siteId)));
        }
    }

    private record EntreeCache(Instant le, Optional<DroitsEffectifs> droits) {
    }

    /** Droits du compte de cet e-mail ; vide si aucun compte. */
    public Optional<DroitsEffectifs> pourEmail(String email) {
        String cle = Compte.normaliserEmail(email);
        if (cle == null) {
            return Optional.empty();
        }
        Instant maintenant = clock.instant();
        EntreeCache e = cache.get(cle);
        if (e != null && Duration.between(e.le(), maintenant).compareTo(Duration.ofSeconds(cacheSecondes)) < 0) {
            return e.droits();
        }
        Optional<DroitsEffectifs> calcules = compteRepository.findByIdentifiantsEmail(cle).map(this::calculer);
        cache.put(cle, new EntreeCache(maintenant, calcules));
        return calcules;
    }

    public DroitsEffectifs calculer(Compte compte) {
        List<Profil> profils = compte.getProfilIds() == null || compte.getProfilIds().isEmpty()
                ? List.of() : profilRepository.findAllById(compte.getProfilIds());
        return calculer(compte, profils);
    }

    /**
     * Comptes actifs avec leurs droits (destinataires des notifications : validateurs RH,
     * Direction, gestionnaires du workflow des bons…).
     */
    public List<DroitsEffectifs> comptesActifs() {
        Map<String, Profil> profils = new LinkedHashMap<>();
        profilRepository.findAll().forEach(p -> profils.put(p.getId(), p));
        List<DroitsEffectifs> l = new ArrayList<>();
        for (Compte c : compteRepository.findByActifTrue()) {
            List<Profil> siens = c.getProfilIds() == null ? List.of()
                    : c.getProfilIds().stream().map(profils::get).filter(java.util.Objects::nonNull).toList();
            DroitsEffectifs d = calculer(c, siens);
            if (d.actif()) {
                l.add(d);
            }
        }
        return l;
    }

    private DroitsEffectifs calculer(Compte compte, List<Profil> profilsDuCompte) {
        Map<String, NiveauDroit> niveaux = new LinkedHashMap<>();
        Set<DroitSensible> sensibles = EnumSet.noneOf(DroitSensible.class);
        List<String> codes = new ArrayList<>();
        if (!profilsDuCompte.isEmpty()) {
            for (Profil p : profilsDuCompte) {
                if (!p.isActif()) {
                    continue;
                }
                codes.add(p.getCode());
                p.droitsParCle().forEach((cle, niveau) -> niveaux.merge(cle, niveau, NiveauDroit::max));
                if (p.getDroitsSensibles() != null) {
                    sensibles.addAll(p.getDroitsSensibles());
                }
            }
        }
        List<String> sites = compte.getPerimetre() == null || compte.getPerimetre().getSiteIds() == null
                ? List.of() : List.copyOf(compte.getPerimetre().getSiteIds());
        return new DroitsEffectifs(
                compte.getId(),
                compte.email(),
                compte.getType(),
                compte.getEmployeId(),
                identiteComptes.de(compte).nomComplet(),
                estActif(compte, LocalDate.now(clock)),
                compte.isMustChangePassword(),
                Collections.unmodifiableMap(niveaux),
                Collections.unmodifiableSet(sensibles),
                List.copyOf(codes),
                sites);
    }

    /** Actif à cette date : ni désactivé, ni expiré (EXTERNE), ni sorti (désactivation programmée). */
    public static boolean estActif(Compte compte, LocalDate aujourdhui) {
        if (!compte.isActif()) {
            return false;
        }
        if (compte.getDateExpiration() != null && aujourdhui.isAfter(compte.getDateExpiration())) {
            return false;
        }
        return compte.getDesactivationProgrammeeLe() == null || aujourdhui.isBefore(compte.getDesactivationProgrammeeLe());
    }

    public void invalider(String email) {
        String cle = Compte.normaliserEmail(email);
        if (cle != null) {
            cache.remove(cle);
        }
    }

    public void invaliderTout() {
        cache.clear();
    }
}
