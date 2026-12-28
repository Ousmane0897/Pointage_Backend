package com.example.Pointage_Cleanic.exception;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Gestion des erreurs propre au module Terrain.
 * <p>
 * Scopé au package {@code controllers.terrain} avec une priorité maximale afin de
 * produire le format attendu par le frontend Terrain : {@code { message, timestamp, status }}.
 * Les autres modules continuent d'utiliser {@link GlobalExceptionHandler}
 * ({@code { error, message }}) qui reste inchangé.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.example.Pointage_Cleanic.controllers.terrain")
public class TerrainExceptionHandler {

    /** Journal des accès (lot 1 / 1g, D6) : chaque refus 403 y est tracé ; absent dans les tests en tranche. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.Pointage_Cleanic.services.comptes.JournalAcces journalAcces;

    private void journalerRefus(jakarta.servlet.http.HttpServletRequest requete) {
        if (journalAcces != null && requete != null) {
            journalAcces.refus(requete.getMethod() + " " + requete.getRequestURI());
        }
    }


    private Map<String, Object> body(String message, HttpStatus status) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        return body;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + " : " + (fe.getDefaultMessage() == null ? "invalide" : fe.getDefaultMessage()))
                .collect(Collectors.joining(" ; "));
        if (message.isBlank()) {
            message = "Validation des champs en erreur";
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(message, HttpStatus.BAD_REQUEST));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body(ex.getMessage(), HttpStatus.NOT_FOUND));
    }

    @ExceptionHandler(TerrainConflitException.class)
    public ResponseEntity<Map<String, Object>> handleConflit(TerrainConflitException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body(ex.getMessage(), HttpStatus.CONFLICT));
    }

    /**
     * Conflits de concurrence (lot 1 / 1d : {@code SiteClient} versionné) : verrou optimiste,
     * transaction rejouée sans succès, doublon d'index unique. Sans ces entrées, le repli
     * {@code Exception} renverrait 500.
     */
    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class,
            ConflitConcurrentException.class,
            org.springframework.dao.DuplicateKeyException.class})
    public ResponseEntity<Map<String, Object>> handleConflitConcurrence(Exception ex) {
        String message = ex instanceof org.springframework.dao.DuplicateKeyException
                ? "Cette valeur existe déjà."
                : "La fiche a été modifiée entre-temps. Rechargez-la puis recommencez.";
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body(message, HttpStatus.CONFLICT));
    }

    /**
     * Paramètres datés (lot 1 / 1c) : date passée 422, valeur invalide 422, doublon 409. Sans cette
     * entrée, le repli {@code Exception} renverrait 500.
     */
    /** Règles du référentiel article (lot 1 / 1e) : même format Terrain, plus le code d'erreur. */
    @ExceptionHandler(ReferentielArticleException.class)
    public ResponseEntity<Map<String, Object>> handleReferentielArticle(ReferentielArticleException ex) {
        Map<String, Object> corps = body(ex.getMessage(), ex.getStatut());
        corps.put("error", ex.getCode());
        return ResponseEntity.status(ex.getStatut()).body(corps);
    }

    /** Règles des référentiels client et fournisseur (lot 1 / 1f) : même format Terrain, plus le code. */
    @ExceptionHandler(ReferentielTiersException.class)
    public ResponseEntity<Map<String, Object>> handleReferentielTiers(ReferentielTiersException ex) {
        Map<String, Object> corps = body(ex.getMessage(), ex.getStatut());
        corps.put("error", ex.getCode());
        return ResponseEntity.status(ex.getStatut()).body(corps);
    }

    /** Fichiers (lot 1 / 1i) : vide, trop volumineux, type non admis… même format Terrain, plus le code. */
    @ExceptionHandler(FichierException.class)
    public ResponseEntity<Map<String, Object>> handleFichier(FichierException ex) {
        Map<String, Object> corps = body(ex.getMessage(), ex.getStatut());
        corps.put("error", ex.getCode());
        return ResponseEntity.status(ex.getStatut()).body(corps);
    }

    @ExceptionHandler(ParametreException.class)
    public ResponseEntity<Map<String, Object>> handleParametre(ParametreException ex) {
        return ResponseEntity.status(ex.getStatus()).body(body(ex.getMessage(), ex.getStatus()));
    }

    /** Refus d'un @PreAuthorize : 403 (sans cette entrée, le repli Exception renverrait 500). */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccesRefuse(AccessDeniedException ex,
                                                                 jakarta.servlet.http.HttpServletRequest requete) {
        journalerRefus(requete);
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(body("Vous n'avez pas le droit d'accéder à cette ressource.", HttpStatus.FORBIDDEN));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(body(ex.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR));
    }
}