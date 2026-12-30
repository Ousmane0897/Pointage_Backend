package com.example.Pointage_Cleanic.controllers;

import com.example.Pointage_Cleanic.Dto.AuthRequest;
import com.example.Pointage_Cleanic.Dto.ChangePasswordRequest;
import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.repositories.comptes.CompteRepository;
import com.example.Pointage_Cleanic.security.JetonsRafraichissement;
import com.example.Pointage_Cleanic.security.JetonsRafraichissement.Emis;
import com.example.Pointage_Cleanic.security.JetonsRafraichissement.RafraichissementRefuse;
import com.example.Pointage_Cleanic.security.JwtUtil;
import com.example.Pointage_Cleanic.services.comptes.DeuxiemeFacteur;
import com.example.Pointage_Cleanic.services.comptes.JournalAcces;
import com.example.Pointage_Cleanic.services.comptes.LimiteurDeuxiemeFacteur;
import com.example.Pointage_Cleanic.services.comptes.PolitiqueDoubleAuthentification;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.comptes.VerrouillageConnexion;
import com.example.Pointage_Cleanic.Dto.comptes.EtapeDeuxiemeFacteurDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Connexion par e-mail et mot de passe (lot 1 / 1g, D9, D6, F018).
 *
 * <ul>
 *   <li>{@code POST /api/login} (public) : jeton d'accès court dans le corps ({@code {token}},
 *       contrat conservé, plus {@code mustChangePassword}) et jeton de rafraîchissement dans le
 *       cookie HttpOnly {@code pointic_rt} (SameSite=Strict, chemin {@code /api/login}) ;</li>
 *   <li>un identifiant inconnu suit le même parcours qu'un compte existant : même code, même
 *       message, même délai (vérification BCrypt factice de Spring), échecs comptés pareil ;</li>
 *   <li>3 échecs en 15 min : identifiant verrouillé 15 min, 423 {@code COMPTE_VERROUILLE} ;</li>
 *   <li>compte désactivé : 403 {@code COMPTE_DESACTIVE}, seulement après un mot de passe juste ;</li>
 *   <li>{@code POST /api/login/rafraichir} (public, cookie) et {@code POST /api/login/deconnexion}
 *       (public, cookie) ;</li>
 *   <li>{@code POST /api/login/change-password} (authentifié) : e-mail du jeton, jamais du corps.</li>
 * </ul>
 * Chaque événement va au journal des accès.
 */
@RestController
@RequestMapping("/api/login")
@RequiredArgsConstructor
public class LoginController {

    public static final String COOKIE = "pointic_rt";
    static final String MESSAGE_ECHEC = "Identifiant ou mot de passe incorrect.";
    static final String MESSAGE_VERROU = "Trop d'essais : connexion bloquée temporairement. Réessayez plus tard.";

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final CompteRepository compteRepository;
    private final PasswordEncoder passwordEncoder;
    private final VerrouillageConnexion verrouillage;
    private final JournalAcces journal;
    private final JetonsRafraichissement jetons;
    private final ServiceDroits serviceDroits;
    private final Clock clock;

    @Value("${securite.cookie.secure:false}")
    private boolean cookieSecure;

    /** Double authentification par SMS (lot 1 / 1k, D9) : quand elle s'applique, voir la politique. */
    private final PolitiqueDoubleAuthentification politique;
    private final DeuxiemeFacteur deuxiemeFacteur;
    private final LimiteurDeuxiemeFacteur limiteur;

    @PostMapping
    @Operation(operationId = "login", responses = {
            @ApiResponse(responseCode = "200", description = "Session ouverte (jeton d'accès, cookie de rafraîchissement)",
                    content = @Content(mediaType = "application/json", schema = @Schema(type = "object"))),
            @ApiResponse(responseCode = "202", description = "Second facteur exigé : code envoyé par SMS, aucun jeton",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = EtapeDeuxiemeFacteurDto.class)))})
    public ResponseEntity<?> login(@RequestBody AuthRequest authRequest) {
        String identifiant = Compte.normaliserEmail(authRequest.getEmail());
        if (verrouillage.verrouilleJusqua(identifiant).isPresent()) {
            journal.connexion(TypeEvenementAcces.CONNEXION_COMPTE_VERROUILLE, identifiant, null, "identifiant verrouillé");
            return erreur(HttpStatus.LOCKED, "COMPTE_VERROUILLE", MESSAGE_VERROU);
        }
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(
                    identifiant == null ? "" : identifiant, authRequest.getPassword() == null ? "" : authRequest.getPassword()));
        } catch (DisabledException e) {
            String compteId = compteRepository.findByIdentifiantsEmail(identifiant).map(Compte::getId).orElse(null);
            journal.connexion(TypeEvenementAcces.CONNEXION_COMPTE_DESACTIVE, identifiant, compteId, "compte inactif");
            return erreur(HttpStatus.FORBIDDEN, "COMPTE_DESACTIVE",
                    "Votre compte est désactivé. Adressez-vous à votre administrateur.");
        } catch (BadCredentialsException e) {
            boolean verrouille = verrouillage.enregistrerEchec(identifiant);
            if (verrouille) {
                journal.connexion(TypeEvenementAcces.VERROUILLAGE, identifiant, null, "seuil d'échecs atteint");
                return erreur(HttpStatus.LOCKED, "COMPTE_VERROUILLE", MESSAGE_VERROU);
            }
            journal.connexion(TypeEvenementAcces.CONNEXION_ECHOUEE, identifiant, null, "identifiants invalides");
            return erreur(HttpStatus.UNAUTHORIZED, "IDENTIFIANTS_INVALIDES", MESSAGE_ECHEC);
        }

        Compte compte = compteRepository.findByIdentifiantsEmail(identifiant).orElseThrow();
        verrouillage.reinitialiser(identifiant);
        switch (politique.pour(compte)) {
            case EXIGEE -> {
                // Second facteur (lot 1 / 1k) : aucun jeton avant le code reçu par SMS.
                try {
                    DeuxiemeFacteur.Defi defi = deuxiemeFacteur.demarrer(compte, identifiant);
                    return ResponseEntity.status(HttpStatus.ACCEPTED).body(etape(defi));
                } catch (DeuxiemeFacteur.Refus r) {
                    return erreur(r.getStatut(), r.getCode(), r.getMessage());
                }
            }
            case INDISPONIBLE -> journal.connexion(TypeEvenementAcces.DEUXIEME_FACTEUR_INDISPONIBLE, identifiant,
                    compte.getId(), "aucun fournisseur SMS : connexion par mot de passe seul");
            case NON_EXIGEE -> {
                // connexion directe
            }
        }
        return connecter(compte, identifiant);
    }

    /**
     * Second facteur (lot 1 / 1k, public) : code reçu par SMS pour l'étape ouverte par
     * {@code POST /api/login}. Réussite : jetons comme une connexion. Codes : 401 {@code CODE_INVALIDE},
     * {@code CODE_EXPIRE}, {@code DEFI_INVALIDE} ; 423 {@code COMPTE_VERROUILLE} au 3ᵉ code faux ;
     * 429 limite de débit.
     */
    @PostMapping("/deuxieme-facteur")
    @Operation(operationId = "verifierDeuxiemeFacteur")
    public ResponseEntity<?> deuxiemeFacteur(@RequestBody DeuxiemeFacteurRequest request, HttpServletRequest http) {
        if (!limiteur.admettre(http.getRemoteAddr())) {
            return erreur(HttpStatus.TOO_MANY_REQUESTS, "TROP_DE_REQUETES", "Trop de requêtes. Réessayez dans une minute.");
        }
        try {
            String compteId = deuxiemeFacteur.verifier(request.defi(), request.code());
            Compte compte = compteRepository.findById(compteId).orElse(null);
            if (compte == null || !ServiceDroits.estActif(compte, java.time.LocalDate.now(clock))) {
                return erreur(HttpStatus.FORBIDDEN, "COMPTE_DESACTIVE",
                        "Votre compte est désactivé. Adressez-vous à votre administrateur.");
            }
            return connecter(compte, compte.email());
        } catch (DeuxiemeFacteur.Refus r) {
            return erreur(r.getStatut(), r.getCode(), r.getMessage());
        }
    }

    /** Nouveau code pour l'étape en cours (lot 1 / 1k, public) : 429 {@code ENVOIS_LIMITES} au-delà des limites. */
    @PostMapping("/deuxieme-facteur/renvoyer")
    @Operation(operationId = "renvoyerDeuxiemeFacteur", responses = @ApiResponse(responseCode = "200",
            description = "Nouveau code envoyé : nouvelle étape (nouveau défi)",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = EtapeDeuxiemeFacteurDto.class))))
    public ResponseEntity<?> renvoyer(@RequestBody RenvoiDeuxiemeFacteurRequest request, HttpServletRequest http) {
        if (!limiteur.admettre(http.getRemoteAddr())) {
            return erreur(HttpStatus.TOO_MANY_REQUESTS, "TROP_DE_REQUETES", "Trop de requêtes. Réessayez dans une minute.");
        }
        try {
            Compte compte = compteRepository.findById(deuxiemeFacteur.compteDe(request.defi())).orElse(null);
            if (compte == null) {
                return erreur(HttpStatus.UNAUTHORIZED, "DEFI_INVALIDE", "Étape inconnue ou terminée. Reconnectez-vous.");
            }
            return ResponseEntity.ok(etape(deuxiemeFacteur.renvoyer(request.defi(), compte)));
        } catch (DeuxiemeFacteur.Refus r) {
            return erreur(r.getStatut(), r.getCode(), r.getMessage());
        }
    }

    /** Corps de la réponse 202 (et de {@code /renvoyer}) : jamais le code. */
    private static EtapeDeuxiemeFacteurDto etape(DeuxiemeFacteur.Defi defi) {
        return new EtapeDeuxiemeFacteurDto(true, defi.defi(), defi.telephoneMasque(), defi.expireDansSecondes(),
                defi.delaiRenvoiSecondes());
    }

    public record DeuxiemeFacteurRequest(String defi, String code) {
    }

    public record RenvoiDeuxiemeFacteurRequest(String defi) {
    }

    private ResponseEntity<?> connecter(Compte compte, String identifiant) {
        compte.setDerniereConnexion(clock.instant());
        compteRepository.save(compte);
        journal.connexion(TypeEvenementAcces.CONNEXION_REUSSIE, identifiant, compte.getId(), null);
        return reponseAvecJetons(compte, jetons.emettre(compte));
    }

    @PostMapping("/rafraichir")
    public ResponseEntity<?> rafraichir(@CookieValue(name = COOKIE, required = false) String cookie) {
        try {
            Emis emis = jetons.rafraichir(cookie);
            return reponseAvecJetons(emis.compte(), emis);
        } catch (RafraichissementRefuse e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString())
                    .body(Map.of("error", "SESSION_EXPIREE", "message", e.getMessage()));
        }
    }

    @PostMapping("/deconnexion")
    public ResponseEntity<Void> deconnexion(@CookieValue(name = COOKIE, required = false) String cookie) {
        jetons.revoquer(cookie).ifPresent(compteId ->
                journal.connexion(TypeEvenementAcces.DECONNEXION, null, compteId, null));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString())
                .build();
    }

    /**
     * Changement de mot de passe du compte connecté (dont la première connexion,
     * {@code mustChangePassword}). Renvoie un nouveau jeton d'accès.
     */
    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestBody ChangePasswordRequest request, Principal principal) {
        if (principal == null || principal.getName() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise"));
        }
        Compte compte = compteRepository.findByIdentifiantsEmail(Compte.normaliserEmail(principal.getName())).orElse(null);
        if (compte == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Utilisateur introuvable"));
        }
        String nouveau = request.getNewPassword();
        if (request.getOldPassword() == null || compte.getMotDePasseHash() == null
                || !passwordEncoder.matches(request.getOldPassword(), compte.getMotDePasseHash())) {
            return ResponseEntity.badRequest().body(Map.of("message", "L'ancien mot de passe est incorrect."));
        }
        if (nouveau == null || !nouveau.equals(request.getConfirmPassword())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Les mots de passe ne correspondent pas."));
        }
        if (nouveau.length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("message", "Le mot de passe doit contenir au moins 6 caractères."));
        }
        compte.setMotDePasseHash(passwordEncoder.encode(nouveau));
        compte.setMustChangePassword(false);
        compteRepository.save(compte);
        serviceDroits.invalider(compte.email());
        return ResponseEntity.ok(Map.of(
                "message", "Mot de passe changé avec succès.",
                "token", jwtUtil.jetonAcces(compte)));
    }

    private ResponseEntity<?> reponseAvecJetons(Compte compte, Emis emis) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("token", jwtUtil.jetonAcces(compte));
        corps.put("mustChangePassword", compte.isMustChangePassword());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(emis.jeton(), emis.dureeRestante()).toString())
                .body(corps);
    }

    private ResponseCookie cookie(String valeur, Duration duree) {
        return ResponseCookie.from(COOKIE, valeur)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/login")
                .maxAge(duree)
                .build();
    }

    private static ResponseEntity<Map<String, String>> erreur(HttpStatus statut, String code, String message) {
        return ResponseEntity.status(statut).body(Map.of("error", code, "message", message));
    }
}
