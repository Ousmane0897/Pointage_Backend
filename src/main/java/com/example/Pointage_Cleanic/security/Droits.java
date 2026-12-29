package com.example.Pointage_Cleanic.security;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits;
import com.example.Pointage_Cleanic.services.comptes.ServiceDroits.DroitsEffectifs;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Optional;
import java.util.Set;

/**
 * Contrôle serveur des droits, utilisé dans les {@code @PreAuthorize} (lot 0, réécrit en 1g pour
 * les 5 niveaux de D9) :
 * <pre>{@code @PreAuthorize("@droits.peut('stock.bonsSortie')")             // niveau déduit de la méthode HTTP
 * @PreAuthorize("@droits.peut('stock.bonsSortie', 'VALIDATION')")        // niveau explicite
 * @PreAuthorize("@droits.peutUnParmi('stock.catalogue', 'stock.etatStock')")
 * @PreAuthorize("@droits.sensible('EXPORTER')")}</pre>
 *
 * <p><b>Source</b> : les droits du compte <b>relus en base</b> ({@link ServiceDroits}, cache de
 * 30 s), jamais un claim du JWT.
 *
 * <p><b>Règles</b> :
 * <ul>
 *   <li>compte inactif (désactivé, expiré, sorti) : toujours refusé ;</li>
 *   <li>{@code peut('cle')} sans niveau : LECTURE pour GET / HEAD, SAISIE sinon (forme du lot 0
 *       conservée, migration progressive) ;</li>
 *   <li>toute route qui valide, approuve, refuse, annule ou clôture déclare son niveau
 *       (VALIDATION ou TOUT), vérifié par {@code NiveauxExplicitesArchTest} (décision C5) ;</li>
 *   <li>{@code 'module.*'} : au moins une sous-rubrique du module au niveau requis ;</li>
 *   <li>{@code 'dashboard'} : sous-rubrique de premier niveau.</li>
 * </ul>
 * Le super-administrateur n'existe plus : la Directrice Générale porte les profils DIRECTION et
 * ADMIN (décisions du 01/12).
 *
 * <p>Les contrôles écrits dans les services ({@code HabilitationStock}, {@code CongeIdentiteService}…)
 * s'appuient sur ce composant et restent en place.
 */
@Component("droits")
@RequiredArgsConstructor
public class Droits {

    private final ServiceDroits serviceDroits;

    // ─── Expressions des @PreAuthorize ──────────────────────────────────────────────────────

    /** Sous-rubrique au niveau déduit de la méthode HTTP. */
    public boolean peut(String cle) {
        return peut(cle, niveauDeLaRequete());
    }

    /** Sous-rubrique au niveau explicite ({@code LECTURE}, {@code SAISIE}, {@code VALIDATION}, {@code TOUT}). */
    public boolean peut(String cle, String niveau) {
        return peut(cle, NiveauDroit.valueOf(niveau));
    }

    /** Au moins une des sous-rubriques, au niveau déduit de la méthode HTTP. */
    public boolean peutUnParmi(String... cles) {
        NiveauDroit requis = niveauDeLaRequete();
        for (String cle : cles) {
            if (peut(cle, requis)) {
                return true;
            }
        }
        return false;
    }

    /** Droit sensible ({@code SALAIRES}, {@code CA_SITES}, {@code PRIX_ACHAT}, {@code EXPORTER}, {@code VALIDER_EN_DERNIER}). */
    public boolean sensible(String droit) {
        return aLeDroitSensible(DroitSensible.valueOf(droit));
    }

    /**
     * Route de décision dont le niveau est vérifié <b>par le service</b> : l'appelant doit être
     * connecté avec un compte actif, et le service tranche (circuit des congés : supérieur, RH,
     * Direction ; voir {@code CongeWorkflowService}). Le niveau est rappelé dans l'expression
     * pour {@code NiveauxExplicitesArchTest}.
     */
    public boolean verifieParLeService(String niveau) {
        NiveauDroit.valueOf(niveau);
        return effectifs().map(DroitsEffectifs::actif).orElse(false);
    }

    /** Compte connecté et actif (libre-service : congés, jours fériés en lecture, Mon espace). */
    public boolean connecte() {
        return effectifs().map(DroitsEffectifs::actif).orElse(false);
    }

    /** Site dans le périmètre du compte (périmètre vide = tous les sites, C6). */
    public boolean dansPerimetre(String siteId) {
        return effectifs().map(d -> d.dansPerimetre(siteId)).orElse(false);
    }

    /**
     * Lecture des paramètres d'un module (lot 1 / 1c) : l'identité de l'entreprise est lue par tout
     * compte actif, comme les règles des fichiers (1i : taille maximale, utile à tout écran qui
     * dépose une pièce) ; les réglages de sécurité, les canaux des notifications (1k) et la liste complète (module absent), par
     * l'administration ({@code parametres.seuils}) ; les autres modules, par un compte qui a au
     * moins une sous-rubrique du module en lecture.
     */
    public boolean peutLireParametres(String module) {
        if ("entreprise".equals(module) || "fichiers".equals(module)) {
            return connecte();
        }
        if (module == null || "securite".equals(module) || "notifications".equals(module)
                || !com.example.Pointage_Cleanic.services.parametres.CatalogueParametres.MODULES.contains(module)) {
            // Liste complète, réglages de sécurité, module inconnu (le service répond alors 404) :
            // l'administration du paramétrage (avant 1g : le super-admin).
            return peut("parametres.seuils", NiveauDroit.LECTURE);
        }
        return peut(module + ".*", NiveauDroit.LECTURE);
    }

    // ─── API des services ────────────────────────────────────────────────────────────────────

    public boolean peut(String cle, NiveauDroit requis) {
        Optional<DroitsEffectifs> d = effectifs();
        if (d.isEmpty() || !d.get().actif() || cle == null || cle.isBlank()) {
            return false;
        }
        if (cle.endsWith(".*")) {
            return d.get().aDansLeModule(cle.substring(0, cle.length() - 2), requis);
        }
        return d.get().a(cle, requis);
    }

    public boolean aLeDroitSensible(DroitSensible droit) {
        return effectifs().map(d -> d.sensible(droit)).orElse(false);
    }

    /** Valideur de l'étape Direction (droit sensible VALIDER_EN_DERNIER, D10). */
    public boolean valideEnDernier() {
        return aLeDroitSensible(DroitSensible.VALIDER_EN_DERNIER);
    }

    public Set<DroitSensible> droitsSensibles() {
        return effectifs().map(DroitsEffectifs::sensibles).orElse(Set.of());
    }

    /** Droits effectifs du compte connecté. */
    /**
     * Droits du compte connecté. Dans une requête HTTP, ils sont lus <b>une fois par requête</b> et
     * gardés dans ses attributs (1k) : le masquage des champs {@code @Sensible} d'une liste les demande
     * pour chaque ligne, ce qui relisait le compte, ses profils et sa fiche autant de fois quand le
     * cache de {@link ServiceDroits} est coupé (tests) ou vient d'expirer. Hors requête (tâche,
     * outbox), aucune mémorisation.
     */
    public Optional<DroitsEffectifs> effectifs() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || a.getName() == null || "anonymousUser".equals(a.getName())) {
            return Optional.empty();
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String cle = ATTRIBUT_EFFECTIFS + a.getName();
            @SuppressWarnings("unchecked")
            Optional<DroitsEffectifs> memo = (Optional<DroitsEffectifs>) attrs.getAttribute(cle, ServletRequestAttributes.SCOPE_REQUEST);
            if (memo == null) {
                memo = serviceDroits.pourEmail(a.getName());
                attrs.setAttribute(cle, memo, ServletRequestAttributes.SCOPE_REQUEST);
            }
            return memo;
        }
        return serviceDroits.pourEmail(a.getName());
    }

    private static final String ATTRIBUT_EFFECTIFS = Droits.class.getName() + ".effectifs.";

    /** LECTURE pour GET / HEAD / OPTIONS (et hors requête), SAISIE sinon. */
    static NiveauDroit niveauDeLaRequete() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest requete = attrs.getRequest();
            String methode = requete.getMethod();
            if ("GET".equalsIgnoreCase(methode) || "HEAD".equalsIgnoreCase(methode) || "OPTIONS".equalsIgnoreCase(methode)) {
                return NiveauDroit.LECTURE;
            }
            return NiveauDroit.SAISIE;
        }
        return NiveauDroit.LECTURE;
    }
}
