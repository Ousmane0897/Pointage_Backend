package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres.Securite;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;

/**
 * Jeton d'accès (lot 1 / 1g, D9 et F018) : HS256, court (paramètre
 * {@code securite.jeton.dureeAccesMinutes}, 15 min), renouvelé par le jeton de rafraîchissement
 * (cookie HttpOnly, {@code JetonsRafraichissement}).
 *
 * <p>Claims : {@code sub} (identifiant de connexion, l'e-mail), {@code compteId}, {@code type},
 * {@code employeId}. <b>Plus aucun droit dans le jeton</b> (ni {@code modules}, ni rôle) : le front
 * lit {@code GET /api/moi/droits}, le serveur relit les droits en base.
 */
@Component
@RequiredArgsConstructor
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    private final ParametreService parametres;
    private final Clock clock;

    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        if (secret.length() < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 characters");
        }
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** Jeton d'accès d'un compte, de la durée du paramètre en vigueur aujourd'hui. */
    public String jetonAcces(Compte compte) {
        return jetonAcces(compte, dureeAcces());
    }

    public String jetonAcces(Compte compte, Duration duree) {
        Instant maintenant = clock.instant();
        return Jwts.builder()
                .setSubject(compte.email())
                .claim("compteId", compte.getId())
                .claim("type", compte.getType() == null ? null : compte.getType().name())
                .claim("employeId", compte.getEmployeId())
                .setIssuedAt(Date.from(maintenant))
                .setExpiration(Date.from(maintenant.plus(duree)))
                .signWith(secretKey, SignatureAlgorithm.HS256)
                .compact();
    }

    public Duration dureeAcces() {
        return Duration.ofMinutes(parametres.entierA(Securite.DUREE_ACCES_MINUTES, LocalDate.now(clock)));
    }

    private Claims claims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(secretKey)
                .setClock(() -> Date.from(clock.instant()))
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    /** Identifiant de connexion (subject). Lève une exception si le jeton est invalide ou expiré. */
    public String extractUsername(String token) {
        return claims(token).getSubject();
    }

    public String extractCompteId(String token) {
        return claims(token).get("compteId", String.class);
    }

    /** Type du compte ({@code INTERNE}, {@code AGENT}…) porté par le jeton. */
    public String extractType(String token) {
        return claims(token).get("type", String.class);
    }

    public boolean validateToken(String token, UserDetails userDetails) {
        return extractUsername(token).equals(userDetails.getUsername());
    }

    /** Clé dérivée du secret, pour le chiffrement du successeur d'un jeton de rafraîchissement. */
    byte[] cleDerivee(String usage) {
        try {
            java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
            return sha.digest((secret + ":" + usage).getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
