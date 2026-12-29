package com.example.Pointage_Cleanic.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Journal des accès (lot 1 / 1g, D6) : chaque refus 403 y est tracé ; absent dans les tests en tranche. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.Pointage_Cleanic.services.comptes.JournalAcces journalAcces;

    private void journalerRefus(jakarta.servlet.http.HttpServletRequest requete) {
        if (journalAcces != null && requete != null) {
            journalAcces.refus(requete.getMethod() + " " + requete.getRequestURI());
        }
    }


    @ExceptionHandler(DisabledException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Map<String, String> handleDisabledException(DisabledException ex) {
        Map<String, String> errorResponse = new HashMap<>();
        errorResponse.put("error", ex.getMessage());
        return errorResponse;
    }

    /**
     * Refus d'un {@code @PreAuthorize} (droit absent, compte non super-admin…). Sans cette
     * entrée, le gestionnaire générique de {@link RuntimeException} renverrait 500.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex,
                                                                  jakarta.servlet.http.HttpServletRequest requete) {
        journalerRefus(requete);
        Map<String, Object> body = new HashMap<>();
        body.put("error", "ACCES_REFUSE");
        body.put("message", "Vous n'avez pas le droit d'accéder à cette ressource.");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(UsernameNotFoundException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleUserNotFoundException(UsernameNotFoundException ex) {
        Map<String, String> errorResponse = new HashMap<>();
        errorResponse.put("error", ex.getMessage());
        return errorResponse;
    }


    @ExceptionHandler(EmployeAlreadyExistsException.class)
    public ResponseEntity<Map<String, Object>> handleEmployeExists(EmployeAlreadyExistsException ex) {

        Map<String, Object> body = new HashMap<>();
        body.put("error", "EMPLOYE_EXISTS");
        body.put("message", ex.getMessage());

        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<Map<String, Object>> handleEmailExists(EmailAlreadyExistsException ex) {

        Map<String, Object> body = new HashMap<>();
        body.put("error", "EMAIL_EXISTS");
        body.put("message", ex.getMessage()); // 👈 C’est ce message qui sera lu par Angular

        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    // ─── Circuit de validation des congés (RH 6.2) ──────────────────────────
    // Le handler générique RuntimeException → 500 capture tout ce qui n'est pas
    // déclaré ici : ces trois handlers sont donc indispensables.

    @ExceptionHandler(CongeAccesRefuseException.class)
    public ResponseEntity<Map<String, Object>> handleCongeAccesRefuse(CongeAccesRefuseException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CONGE_ACCES_REFUSE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(CongeTransitionInterditeException.class)
    public ResponseEntity<Map<String, Object>> handleCongeTransitionInterdite(
            CongeTransitionInterditeException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CONGE_TRANSITION_INTERDITE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(CongeInvalideException.class)
    public ResponseEntity<Map<String, Object>> handleCongeInvalide(CongeInvalideException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CONGE_INVALIDE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }

    // ─── Historique des affectations par site (RH 6.1) ──────────────────────
    // Même raison que ci-dessus : sans cette entrée, la perte d'une affectation
    // close sortirait en 500 via le handler RuntimeException.

    @ExceptionHandler(AffectationInvalideException.class)
    public ResponseEntity<Map<String, Object>> handleAffectationInvalide(
            AffectationInvalideException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "AFFECTATION_INVALIDE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }

    // ─── Calendrier des jours fériés (RH 6.2) ───────────────────────────────

    /**
     * ⚠ Handler explicite obligatoire, pour la même raison que les précédents : sans lui,
     * {@link #handleRuntime} attraperait l'exception et rendrait <b>500</b> au lieu de 409,
     * une annotation {@code @ResponseStatus} n'étant consultée qu'à défaut de handler.
     */
    @ExceptionHandler(JourFerieConflitException.class)
    public ResponseEntity<Map<String, Object>> handleJourFerieConflit(JourFerieConflitException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "JOUR_FERIE_CONFLIT");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "VALIDATION_ERROR");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * Verrou optimiste ({@code @Version}, lot 1 / 1a, D1) : le document a changé entre la lecture
     * et l'écriture. Rien n'est écrit ; le client relit puis recommence.
     */
    @ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> handleConflitVersion(
            org.springframework.dao.OptimisticLockingFailureException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CONFLIT_VERSION");
        body.put("message", "Ces données ont été modifiées entre-temps par quelqu'un d'autre. Rechargez puis recommencez.");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /** Conflit d'écriture rejoué sans succès par {@code ExecuteurTransactionnel}. */
    @ExceptionHandler(ConflitConcurrentException.class)
    public ResponseEntity<Map<String, Object>> handleConflitConcurrent(ConflitConcurrentException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CONFLIT_CONCURRENT");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /** Paramètres datés et listes de choix (lot 1 / 1c) : code et statut portés par l'exception. */
    @ExceptionHandler(ParametreException.class)
    public ResponseEntity<Map<String, Object>> handleParametre(ParametreException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", ex.getCode());
        body.put("message", ex.getMessage());
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    /** Règles du référentiel article (lot 1 / 1e) : code et statut portés par l'exception. */
    @ExceptionHandler(ReferentielArticleException.class)
    public ResponseEntity<Map<String, Object>> handleReferentielArticle(ReferentielArticleException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", ex.getCode());
        body.put("message", ex.getMessage());
        return ResponseEntity.status(ex.getStatut()).body(body);
    }

    /** Règles des référentiels client, fournisseur, contrat et grille (lot 1 / 1f). */
    @ExceptionHandler(ReferentielTiersException.class)
    public ResponseEntity<Map<String, Object>> handleReferentielTiers(ReferentielTiersException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", ex.getCode());
        body.put("message", ex.getMessage());
        return ResponseEntity.status(ex.getStatut()).body(body);
    }

    /** Règles des fichiers et pièces jointes (lot 1 / 1i). */
    @ExceptionHandler(FichierException.class)
    public ResponseEntity<Map<String, Object>> handleFichier(FichierException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", ex.getCode());
        body.put("message", ex.getMessage());
        return ResponseEntity.status(ex.getStatut()).body(body);
    }

    /** Transition d'état refusée sur un objet du socle (lot 1 / 1b). */
    @ExceptionHandler(TransitionInterditeException.class)
    public ResponseEntity<Map<String, Object>> handleTransitionInterdite(TransitionInterditeException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "TRANSITION_INTERDITE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /**
     * Violation d'un index unique (index réellement créés depuis 1a, D3). Le message du pilote
     * (nom d'index, valeur en double) n'est pas renvoyé au client.
     */
    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    public ResponseEntity<Map<String, Object>> handleDoublon(org.springframework.dao.DuplicateKeyException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "DOUBLON");
        body.put("message", "Un enregistrement avec la même valeur unique existe déjà.");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, String>> handleRuntime(RuntimeException ex) {
        Map<String, String> body = new HashMap<>();
        body.put("error", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(body);
    }

    @ExceptionHandler(jakarta.mail.MessagingException.class)
    public ResponseEntity<Map<String, String>> handleMessaging(jakarta.mail.MessagingException ex) {
        Map<String, String> body = new HashMap<>();
        body.put("error", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(body);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleResourceNotFound(ResourceNotFoundException ex) {

        Map<String, Object> body = new HashMap<>();
        body.put("error", "NOT_FOUND");
        body.put("message", ex.getMessage());

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    @ExceptionHandler(BulkInsertPartialFailureException.class)
    public ResponseEntity<Map<String, Object>> handleBulkInsertPartialFailure(
            BulkInsertPartialFailureException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "BULK_INSERT_PARTIAL_FAILURE");
        body.put("message", ex.getMessage());
        body.put("idsDejaInseres", ex.getIdsDejaInseres());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @ExceptionHandler(StockChimieInsuffisantException.class)
    public ResponseEntity<Map<String, Object>> handleStockChimieInsuffisant(StockChimieInsuffisantException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "STOCK_CHIMIE_INSUFFISANT");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(TransitionOfInterditeException.class)
    public ResponseEntity<Map<String, Object>> handleTransitionOfInterdite(TransitionOfInterditeException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "TRANSITION_OF_INTERDITE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(ControleQualiteInvalideException.class)
    public ResponseEntity<Map<String, Object>> handleControleQualiteInvalide(ControleQualiteInvalideException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CONTROLE_QUALITE_INVALIDE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(EntiteReferenceeException.class)
    public ResponseEntity<Map<String, Object>> handleEntiteReferencee(EntiteReferenceeException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "ENTITE_REFERENCEE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(ProductionException.class)
    public ResponseEntity<Map<String, Object>> handleProductionGeneric(ProductionException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "PRODUCTION_ERROR");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(StockConflitException.class)
    public ResponseEntity<Map<String, Object>> handleStockConflit(StockConflitException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "STOCK_CONFLICT");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /**
     * Le handler générique {@code RuntimeException → 500} capture tout ce qui n'est pas déclaré
     * ici : sans cette entrée, le refus de suppression définitive sortirait en 500.
     */
    /** Garde-fous des comptes et profils (lot 1 / 1g, D9). */
    @ExceptionHandler(GardeFouComptesException.class)
    public ResponseEntity<Map<String, Object>> handleGardeFouComptes(GardeFouComptesException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", ex.getCode());
        body.put("message", ex.getMessage());
        return ResponseEntity.status(ex.getStatut()).body(body);
    }

    /** Second facteur et numéro de sécurité (lot 1 / 1k) : code et statut portés par le refus. */
    @ExceptionHandler(com.example.Pointage_Cleanic.services.comptes.DeuxiemeFacteur.Refus.class)
    public ResponseEntity<Map<String, Object>> handleRefusDeuxiemeFacteur(
            com.example.Pointage_Cleanic.services.comptes.DeuxiemeFacteur.Refus ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", ex.getCode());
        body.put("message", ex.getMessage());
        return ResponseEntity.status(ex.getStatut()).body(body);
    }

    /** Champ sensible écrit sans le droit (lot 1 / 1g, C2). */
    @ExceptionHandler(ChampSensibleException.class)
    public ResponseEntity<Map<String, Object>> handleChampSensible(ChampSensibleException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "CHAMP_SENSIBLE");
        body.put("message", ex.getMessage());
        body.put("champ", ex.getChamp());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(StockAccesRefuseException.class)
    public ResponseEntity<Map<String, Object>> handleStockAccesRefuse(StockAccesRefuseException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "STOCK_ACCES_REFUSE");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    /** Débit gardé refusé (lot 1 / 1a, D1.5) : même 422 qu'avant, code d'erreur précis. */
    @ExceptionHandler(StockInsuffisantException.class)
    public ResponseEntity<Map<String, Object>> handleStockInsuffisant(StockInsuffisantException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "STOCK_INSUFFISANT");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }

    @ExceptionHandler(StockOperationException.class)
    public ResponseEntity<Map<String, Object>> handleStockOperation(StockOperationException ex) {
        Map<String, Object> body = new HashMap<>();
        body.put("error", "STOCK_OPERATION_ERROR");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        List<Map<String, String>> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of(
                        "field", fe.getField(),
                        "message", fe.getDefaultMessage() == null ? "" : fe.getDefaultMessage()
                ))
                .collect(Collectors.toList());

        Map<String, Object> body = new HashMap<>();
        body.put("error", "VALIDATION_ERROR");
        body.put("message", "Validation des champs en erreur");
        body.put("errors", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }


    // Optionnel : gestion d'autres exceptions
}

