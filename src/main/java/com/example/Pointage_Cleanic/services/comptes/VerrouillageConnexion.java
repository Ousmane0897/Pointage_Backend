package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.TentativeConnexion;
import com.example.Pointage_Cleanic.repositories.comptes.TentativeConnexionRepository;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Securite;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.Optional;

/**
 * Blocage après trop d'échecs de connexion (lot 1 / 1g, D6, CDC §14 : « blocage temporaire après
 * 3 codes faux ») : {@code securite.connexion.echecsAvantBlocage} échecs dans
 * {@code fenetreEchecsMinutes} verrouillent l'<b>identifiant saisi</b> pendant
 * {@code dureeBlocageMinutes}. Compté aussi pour un identifiant inconnu : la réponse ne révèle pas
 * si le compte existe. Distinct du limiteur du kiosque ({@code pointage.limite.*}).
 */
@Service
@RequiredArgsConstructor
public class VerrouillageConnexion {

    private final TentativeConnexionRepository repository;
    private final ParametreService parametres;
    private final Clock clock;

    /** Fin du verrouillage en cours, s'il y en a un. */
    public Optional<Instant> verrouilleJusqua(String identifiant) {
        String id = Compte.normaliserEmail(identifiant);
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        Instant maintenant = clock.instant();
        return repository.findById(id)
                .map(TentativeConnexion::getVerrouilleJusqua)
                .filter(fin -> fin.isAfter(maintenant));
    }

    /** Compte un échec ; vrai si cet échec déclenche le verrouillage. */
    public boolean enregistrerEchec(String identifiant) {
        String id = Compte.normaliserEmail(identifiant);
        if (id == null || id.isBlank()) {
            return false;
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        Instant maintenant = clock.instant();
        long seuil = parametres.entierA(Securite.ECHECS_AVANT_BLOCAGE, aujourdhui);
        Duration fenetre = Duration.ofMinutes(parametres.entierA(Securite.FENETRE_ECHECS_MINUTES, aujourdhui));
        Duration blocage = Duration.ofMinutes(parametres.entierA(Securite.DUREE_BLOCAGE_MINUTES, aujourdhui));

        TentativeConnexion t = repository.findById(id).orElseGet(() -> TentativeConnexion.builder().id(id).build());
        if (t.getPremierEchecLe() == null || Duration.between(t.getPremierEchecLe(), maintenant).compareTo(fenetre) > 0) {
            t.setPremierEchecLe(maintenant);
            t.setEchecs(0);
        }
        t.setEchecs(t.getEchecs() + 1);
        boolean verrouille = t.getEchecs() >= seuil;
        if (verrouille) {
            t.setVerrouilleJusqua(maintenant.plus(blocage));
            t.setEchecs(0);
            t.setPremierEchecLe(null);
        }
        Instant expire = maintenant.plus(fenetre);
        if (t.getVerrouilleJusqua() != null && t.getVerrouilleJusqua().isAfter(expire)) {
            expire = t.getVerrouilleJusqua();
        }
        t.setExpireLe(Date.from(expire));
        repository.save(t);
        return verrouille;
    }

    /** Connexion réussie ou mot de passe réinitialisé : remise à zéro. */
    public void reinitialiser(String identifiant) {
        String id = Compte.normaliserEmail(identifiant);
        if (id == null || id.isBlank()) {
            return;
        }
        repository.findById(id).ifPresent(t -> {
            t.setEchecs(0);
            t.setPremierEchecLe(null);
            t.setVerrouilleJusqua(null);
            t.setExpireLe(Date.from(clock.instant()));
            repository.save(t);
        });
    }
}
