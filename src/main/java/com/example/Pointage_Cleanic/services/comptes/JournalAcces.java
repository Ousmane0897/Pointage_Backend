package com.example.Pointage_Cleanic.services.comptes;

import com.example.Pointage_Cleanic.Enum.comptes.TypeEvenementAcces;
import com.example.Pointage_Cleanic.configurations.CorrelationId;
import com.example.Pointage_Cleanic.entities.comptes.EntreeAcces;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Journal des accès (lot 1 / 1g, D6, CDC §13.1) : connexions, échecs, verrouillages, refus,
 * changements de droits, actions sensibles. <b>Insertion seulement</b> : aucune mise à jour, aucune
 * suppression ; la lecture est réservée au droit {@code parametres.journaux}.
 *
 * <p>Écrit hors transaction pour les événements de connexion (un échec doit être tracé même si
 * rien d'autre n'est écrit) ; dans la transaction métier pour un changement de droits, comme le
 * journal d'audit. Une panne d'écriture d'un événement de connexion est journalisée sans bloquer.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JournalAcces {

    public static final String COLLECTION = "journal_acces";

    private final MongoTemplate mongoTemplate;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    /** Événement de connexion (identifiant saisi, compte éventuel). */
    public void connexion(TypeEvenementAcces type, String identifiantSaisi, String compteId, String motif) {
        ecrire(EntreeAcces.builder()
                .type(type)
                .identifiantSaisi(masquer(identifiantSaisi))
                .compteId(compteId)
                .motif(motif), false);
    }

    /** Changement sur un compte ou un profil, par le compte connecté. */
    public void changement(TypeEvenementAcces type, String compteCibleId, String motif, Map<String, Object> details) {
        ecrire(EntreeAcces.builder()
                .type(type)
                .compteId(compteCibleId)
                .auteurId(currentUserProvider.currentUserId())
                .auteurNom(currentUserProvider.currentUserNom())
                .motif(motif)
                .details(details), true);
    }

    /** Action sensible du compte connecté (export de la paie, consultation des salaires…). */
    public void action(TypeEvenementAcces type, String motif) {
        ecrire(EntreeAcces.builder()
                .type(type)
                .compteId(currentUserProvider.currentUserId())
                .auteurId(currentUserProvider.currentUserId())
                .auteurNom(currentUserProvider.currentUserNom())
                .motif(motif), false);
    }

    /**
     * Consultation d'un fichier sensible par le compte connecté (lot 1 / 1i) : identifiant du fichier,
     * type de son propriétaire et catégorie, jamais le nom du fichier.
     */
    public void consultationFichier(String fichierId, String typeProprietaire, String categorie) {
        ecrire(EntreeAcces.builder()
                .type(TypeEvenementAcces.CONSULTATION_FICHIER)
                .compteId(currentUserProvider.currentUserId())
                .auteurId(currentUserProvider.currentUserId())
                .auteurNom(currentUserProvider.currentUserNom())
                .motif(categorie)
                // Octets d'avant 1i pas encore repris (0055) : pas encore d'identifiant de fichier.
                .details(Map.of("fichierId", fichierId == null ? "AVANT_REPRISE" : fichierId,
                        "proprietaireType", typeProprietaire, "categorie", categorie)), false);
    }

    /** Refus d'accès (403) du compte connecté. */
    public void refus(String chemin) {
        ecrire(EntreeAcces.builder()
                .type(TypeEvenementAcces.ACCES_REFUSE)
                .identifiantSaisi(masquer(currentUserProvider.currentEmail()))
                .compteId(currentUserProvider.currentUserId())
                .motif(chemin), false);
    }

    private void ecrire(EntreeAcces.EntreeAccesBuilder b, boolean propagerErreur) {
        HttpServletRequest requete = requete();
        EntreeAcces e = b.le(clock.instant())
                .ip(requete == null ? null : requete.getRemoteAddr())
                .userAgent(requete == null ? null : tronquer(requete.getHeader("User-Agent")))
                .correlationId(CorrelationId.courant())
                .build();
        try {
            mongoTemplate.insert(e, COLLECTION);
        } catch (RuntimeException ex) {
            if (propagerErreur) {
                throw ex;
            }
            log.warn("Journal des accès : écriture impossible ({}) : {}", e.getType(), ex.getClass().getSimpleName());
        }
    }

    /** Lecture filtrée et paginée, du plus récent au plus ancien. */
    public Page<EntreeAcces> rechercher(String compteId, TypeEvenementAcces type, Instant du, Instant au, Pageable page) {
        List<Criteria> c = new ArrayList<>();
        if (compteId != null && !compteId.isBlank()) {
            c.add(Criteria.where("compteId").is(compteId));
        }
        if (type != null) {
            c.add(Criteria.where("type").is(type));
        }
        if (du != null || au != null) {
            Criteria le = Criteria.where("le");
            if (du != null) {
                le = le.gte(du);
            }
            if (au != null) {
                le = le.lt(au);
            }
            c.add(le);
        }
        Query q = c.isEmpty() ? new Query() : new Query(new Criteria().andOperator(c.toArray(Criteria[]::new)));
        long total = mongoTemplate.count(q, EntreeAcces.class, COLLECTION);
        q.with(Sort.by(Sort.Direction.DESC, "le")).with(page);
        return new PageImpl<>(mongoTemplate.find(q, EntreeAcces.class, COLLECTION), page, total);
    }

    /** {@code d*****@cleanic.sn} : jamais l'identifiant saisi en clair. */
    public static String masquer(String identifiant) {
        if (identifiant == null || identifiant.isBlank()) {
            return null;
        }
        String id = identifiant.trim().toLowerCase(Locale.ROOT);
        int a = id.indexOf('@');
        if (a < 0) {
            return id.length() <= 2 ? "**" : id.charAt(0) + "*".repeat(id.length() - 2) + id.charAt(id.length() - 1);
        }
        if (a <= 1) {
            return "*" + id.substring(a);
        }
        return id.charAt(0) + "*".repeat(a - 1) + id.substring(a);
    }

    private static String tronquer(String s) {
        return s == null || s.length() <= 300 ? s : s.substring(0, 300);
    }

    private static HttpServletRequest requete() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null;
    }
}
