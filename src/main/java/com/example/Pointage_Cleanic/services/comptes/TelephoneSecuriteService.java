package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Dto.comptes.TelephoneSecuriteDto;
import com.example.Pointage_Cleanic.Dto.comptes.TelephoneSecuriteRequests.EtapeVerification;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.exception.GardeFouComptesException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import com.example.Pointage_Cleanic.services.sms.ServiceSms;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Numéro du second facteur (lot 1 / 1k, décision du 28/12) : {@code identifiants.telephone} du
 * compte, jamais repris de la fiche du Personnel.
 * <ul>
 *   <li>le titulaire le change avec son mot de passe, plus un code envoyé au nouveau numéro quand un
 *       fournisseur SMS est disponible (202, puis {@code /verifier}) ; sans fournisseur, le numéro est
 *       enregistré tout de suite (200). Un mot de passe faux compte comme un échec de connexion
 *       ({@link VerrouillageConnexion}) ;</li>
 *   <li>pour un autre compte, seul un compte DIRECTION le change ou le retire (403
 *       {@code RESERVE_DIRECTION}), jamais pour lui-même (403 {@code AUTO_MODIFICATION}), avec un
 *       motif ;</li>
 *   <li>numéro normalisé {@code +221…} ({@link Normalisation#telephone}, 400 sinon), unique (409
 *       {@code TELEPHONE_DEJA_UTILISE}) ; tout changement va au journal des accès
 *       ({@code MODIFICATION_TELEPHONE_SECURITE}) et au journal d'audit, numéros masqués ; les étapes
 *       en cours du compte sont invalidées.</li>
 * </ul>
 * Le SMS part hors transaction (écart 1 de 1k) ; l'enregistrement du numéro est transactionnel.
 */
@Service
@RequiredArgsConstructor
public class TelephoneSecuriteService {

    private static final String OBJET = "Compte";
    private static final int MOTIF_MIN = 10;

    private final CompteRepository compteRepository;
    private final CurrentUserProvider currentUserProvider;
    private final ServiceDroits serviceDroits;
    private final PasswordEncoder passwordEncoder;
    private final VerrouillageConnexion verrouillage;
    private final DeuxiemeFacteur deuxiemeFacteur;
    private final PolitiqueDoubleAuthentification politique;
    private final JournalAcces journalAcces;
    private final JournalAudit journalAudit;
    private final ExecuteurTransactionnel executeur;

    /** Résultat du changement par le titulaire : numéro enregistré, ou étape de vérification ouverte. */
    public record Resultat(TelephoneSecuriteDto enregistre, EtapeVerification etape) {
    }

    public TelephoneSecuriteDto etat() {
        return dto(courant());
    }

    /** Le titulaire change son numéro. */
    public Resultat changerParTitulaire(String motDePasse, String telephone) {
        Compte compte = courant();
        String identifiant = compte.email();
        if (verrouillage.verrouilleJusqua(identifiant).isPresent()) {
            throw new DeuxiemeFacteur.Refus(HttpStatus.LOCKED, "COMPTE_VERROUILLE",
                    "Trop d'échecs : réessayez dans quelques minutes.");
        }
        if (motDePasse == null || compte.getMotDePasseHash() == null
                || !passwordEncoder.matches(motDePasse, compte.getMotDePasseHash())) {
            if (verrouillage.enregistrerEchec(identifiant)) {
                journalAcces.connexion(TypeEvenementAcces.VERROUILLAGE, identifiant, compte.getId(),
                        "mot de passe faux au changement du numéro de sécurité");
                throw new DeuxiemeFacteur.Refus(HttpStatus.LOCKED, "COMPTE_VERROUILLE",
                        "Trop d'échecs : réessayez dans quelques minutes.");
            }
            throw new DeuxiemeFacteur.Refus(HttpStatus.BAD_REQUEST, "MOT_DE_PASSE_INCORRECT",
                    "Le mot de passe est incorrect.");
        }
        verrouillage.reinitialiser(identifiant);
        String numero = normaliser(telephone);
        controlerUnicite(numero, compte.getId());
        if (politique.fournisseurDisponible()) {
            DeuxiemeFacteur.Defi d = deuxiemeFacteur.demarrerVerification(compte, numero);
            return new Resultat(null, new EtapeVerification(true, d.defi(), d.telephoneMasque(), d.expireDansSecondes()));
        }
        return new Resultat(enregistrer(compte.getId(), numero, null, "titulaire, sans vérification (aucun fournisseur SMS)"), null);
    }

    /** Code reçu au nouveau numéro : le numéro vérifié est enregistré. */
    public TelephoneSecuriteDto verifierParTitulaire(String defi, String code) {
        Compte compte = courant();
        String numero = deuxiemeFacteur.verifierNumero(defi, code, compte.getId());
        controlerUnicite(numero, compte.getId());
        return enregistrer(compte.getId(), numero, null, "titulaire, numéro vérifié par SMS");
    }

    /** Un compte DIRECTION change (ou retire, {@code telephone} vide) le numéro d'un autre compte. */
    public TelephoneSecuriteDto changerParDirection(String compteId, String telephone, String motif) {
        DroitsEffectifs auteur = serviceDroits.pourEmail(currentUserProvider.currentEmail())
                .filter(DroitsEffectifs::actif)
                .orElseThrow(() -> new AccessDeniedException("Compte inactif"));
        if (Objects.equals(auteur.compteId(), compteId)) {
            throw GardeFouComptesException.autoModification();
        }
        if (!auteur.aLeProfil(Profil.DIRECTION)) {
            throw new GardeFouComptesException(HttpStatus.FORBIDDEN, "RESERVE_DIRECTION",
                    "Seul un compte Direction change le numéro de sécurité d'un autre compte.");
        }
        if (motif == null || motif.trim().length() < MOTIF_MIN) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MIN + " caractères).");
        }
        if (!compteRepository.existsById(compteId)) {
            throw new ResourceNotFoundException("Compte introuvable : " + compteId);
        }
        String numero = telephone == null || telephone.isBlank() ? null : normaliser(telephone);
        if (numero != null) {
            controlerUnicite(numero, compteId);
        }
        return enregistrer(compteId, numero, motif.trim(), "Direction");
    }

    // ─── Outils ─────────────────────────────────────────────────────────────────────────────

    private TelephoneSecuriteDto enregistrer(String compteId, String numero, String motif, String par) {
        Compte enregistre = executeur.executer(() -> {
            Compte c = compteRepository.findById(compteId)
                    .orElseThrow(() -> new ResourceNotFoundException("Compte introuvable : " + compteId));
            String ancien = DeuxiemeFacteur.numeroDe(c);
            if (c.getIdentifiants() == null) {
                c.setIdentifiants(new Compte.Identifiants());
            }
            c.getIdentifiants().setTelephone(numero);
            Compte s = compteRepository.save(c);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, compteId, null,
                    trace(ancien), trace(numero), motif == null ? "numéro de sécurité (" + par + ")" : motif);
            journalAcces.changement(TypeEvenementAcces.MODIFICATION_TELEPHONE_SECURITE, compteId, motif,
                    details("ancien", ServiceSms.masquer(ancien), "nouveau", ServiceSms.masquer(numero), "par", par));
            return s;
        });
        deuxiemeFacteur.invaliderEtapes(compteId);
        return dto(enregistre);
    }

    private TelephoneSecuriteDto dto(Compte c) {
        return new TelephoneSecuriteDto(ServiceSms.masquer(DeuxiemeFacteur.numeroDe(c)),
                politique.exigeeParProfils(c), politique.fournisseurDisponible());
    }

    private Compte courant() {
        return currentUserProvider.compteCourant().orElseThrow(() -> new AccessDeniedException("Compte inconnu"));
    }

    private static String normaliser(String telephone) {
        Normalisation.Telephone t = Normalisation.telephone(telephone);
        if (t.valeur() == null) {
            throw new IllegalArgumentException("Numéro invalide : un mobile du Sénégal est attendu (+221 7X XXX XX XX).");
        }
        return t.valeur();
    }

    private void controlerUnicite(String numero, String compteId) {
        Optional<Compte> autre = compteRepository.findByIdentifiantsTelephone(numero);
        if (autre.isPresent() && !autre.get().getId().equals(compteId)) {
            throw new GardeFouComptesException(HttpStatus.CONFLICT, "TELEPHONE_DEJA_UTILISE",
                    "Ce numéro est déjà celui d'un autre compte.");
        }
    }

    /** Valeur pour le différentiel d'audit : numéro masqué, jamais en clair. */
    private static Map<String, Object> trace(String numero) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("telephoneSecurite", ServiceSms.masquer(numero));
        return m;
    }

    private static Map<String, Object> details(Object... paires) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < paires.length; i += 2) {
            m.put((String) paires[i], paires[i + 1]);
        }
        return m;
    }
}
