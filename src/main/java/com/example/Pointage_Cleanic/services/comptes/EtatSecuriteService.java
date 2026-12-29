package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.EtatSecuriteDto;
import com.example.Pointage_Cleanic.Dto.comptes.EtatSecuriteDto.CompteSansNumero;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.repositories.comptes.ProfilRepository;
import com.example.Pointage_Cleanic.services.sms.EtatSms;
import com.example.Pointage_Cleanic.services.sms.FournisseurSms;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * État de la sécurité (lot 1 / 1k, B6). Seuls les comptes <b>actifs</b> comptent (désactivés,
 * accès externes expirés et sorties atteintes exclus). Lecture en trois requêtes : comptes actifs,
 * profils, fiches des comptes sans numéro.
 */
@Service
@RequiredArgsConstructor
public class EtatSecuriteService {

    /** Comptes DIRECTION actifs avec numéro exigés avant le branchement (correction du 28/12). */
    public static final int DIRECTION_AVEC_NUMERO_MIN = 2;

    private final CompteRepository compteRepository;
    private final ProfilRepository profilRepository;
    private final PolitiqueDoubleAuthentification politique;
    private final FournisseurSms fournisseur;
    private final IdentiteComptes identiteComptes;
    private final Clock clock;

    public EtatSecuriteDto etat() {
        LocalDate aujourdhui = LocalDate.now(clock);
        Map<String, Profil> profils = new LinkedHashMap<>();
        profilRepository.findAll().forEach(p -> profils.put(p.getId(), p));

        long exigeant = 0;
        long directionAvecNumero = 0;
        List<Compte> sansNumero = new ArrayList<>();
        for (Compte c : compteRepository.findByActifTrue()) {
            if (!ServiceDroits.estActif(c, aujourdhui)) {
                continue;
            }
            List<Profil> siens = profilsDe(c, profils);
            boolean aNumero = DeuxiemeFacteur.numeroDe(c) != null;
            if (siens.stream().anyMatch(PolitiqueDoubleAuthentification::exige)) {
                exigeant++;
                if (!aNumero) {
                    sansNumero.add(c);
                }
            }
            if (aNumero && siens.stream().anyMatch(p -> p.isActif() && Profil.DIRECTION.equals(p.getCode()))) {
                directionAvecNumero++;
            }
        }

        Map<String, com.example.Pointage_Cleanic.entities.rh.DossierEmploye> fiches = identiteComptes.fiches(sansNumero);
        List<CompteSansNumero> liste = sansNumero.stream()
                .map(c -> new CompteSansNumero(c.getId(), identiteComptes.de(c, fiches).nomComplet(),
                        profilsDe(c, profils).stream().map(Profil::getCode).toList()))
                .sorted(Comparator.comparing(CompteSansNumero::nomComplet, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();

        boolean disponible = fournisseur.disponible();
        return new EtatSecuriteDto(
                fournisseur.nom(),
                disponible,
                disponible ? null : EtatSms.MESSAGE_INDISPONIBLE,
                politique.demandee(),
                politique.effective(),
                raison(politique.demandee(), disponible),
                exigeant,
                sansNumero.size(),
                directionAvecNumero,
                disponible && sansNumero.isEmpty() && directionAvecNumero >= DIRECTION_AVEC_NUMERO_MIN,
                liste);
    }

    private static String raison(boolean demandee, boolean disponible) {
        if (!demandee) {
            return "Désactivée par l'exploitation (SECURITE_DOUBLE_AUTHENTIFICATION_ACTIVE=false).";
        }
        if (!disponible) {
            return "Demandée, mais aucun fournisseur SMS n'est disponible : connexion par mot de passe seul.";
        }
        return "Active : un code par SMS est demandé aux comptes dont un profil l'exige.";
    }

    private static List<Profil> profilsDe(Compte c, Map<String, Profil> profils) {
        return c.getProfilIds() == null ? List.of()
                : c.getProfilIds().stream().map(profils::get).filter(Objects::nonNull).toList();
    }
}
