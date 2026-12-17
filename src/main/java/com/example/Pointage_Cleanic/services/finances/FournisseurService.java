package com.example.Pointage_Cleanic.services.finances;

import com.example.Pointage_Cleanic.Dto.finances.FournisseurDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.finances.Fournisseur;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.finances.FournisseurRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.parametres.ListeChoixService;
import com.example.Pointage_Cleanic.services.referentiels.LiensTiers;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielFournisseurLecture;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import com.example.Pointage_Cleanic.services.tiers.RegleTiers;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Fiches fournisseur (lot 1 / 1f, D8, CDC §11.5), tenues par les Finances ({@code finances.fournisseurs}).
 * Code attribué par le serveur ; NINEA et raison sociale normalisée uniques (409 {@code DOUBLON}) ;
 * désactivation motivée, refusée si le fournisseur est encore utilisé (409 {@code TIERS_UTILISE}).
 * Chaque écriture est tracée au journal d'audit, dans sa transaction.
 */
@Service
@RequiredArgsConstructor
public class FournisseurService {

    static final String OBJET = "FOURNISSEUR";
    static final int TAILLE_MAX = 200;
    /** Liste des conditions de paiement (D8), déclarée vide : la Direction la remplit (Seuils et listes). */
    public static final String LISTE_CONDITIONS = "entreprise.conditionsPaiement";

    private final FournisseurRepository repository;
    private final MongoTemplate mongoTemplate;
    private final CodesTiers codes;
    private final LiensTiers liens;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journalAudit;
    private final ListeChoixService listes;

    public PageResponse<FournisseurDto> lister(String q, Boolean actif, int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAILLE_MAX),
                Sort.by("raisonSociale").ascending()));
        ReferentielFournisseurLecture.critereRecherche(q).ifPresent(query::addCriteria);
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        List<FournisseurDto> contenu = enDto(mongoTemplate.find(query, Fournisseur.class));
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), Fournisseur.class);
        return new PageResponse<>(contenu, total);
    }

    public FournisseurDto parId(String id) {
        return enDto(charger(id));
    }

    public FournisseurDto creer(FournisseurDto dto) {
        Fournisseur enregistre = executeur.executer(() -> {
            LocalDateTime maintenant = LocalDateTime.now();
            Fournisseur c = Fournisseur.builder().actif(true).createdAt(maintenant).updatedAt(maintenant).build();
            appliquer(dto, c);
            c.setCode(codes.suivant(CodesTiers.FOURNISSEUR));
            Fournisseur sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.CREATION, OBJET, sauve.getId(), sauve.getCode(), null, sauve, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Modification de la fiche ; le code ne change pas, l'état actif non plus. */
    public FournisseurDto modifier(String id, FournisseurDto dto) {
        Fournisseur enregistre = executeur.executer(() -> {
            Fournisseur c = charger(id);
            if (dto.getVersion() != null && !Objects.equals(dto.getVersion(), c.getVersion())) {
                throw new org.springframework.dao.OptimisticLockingFailureException(
                        "Le fournisseur a été modifié entre-temps : rechargez la fiche");
            }
            Fournisseur avant = c.toBuilder().build();
            appliquer(dto, c);
            c.setUpdatedAt(LocalDateTime.now());
            Fournisseur sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, c.getCode(), avant, sauve, null);
            return sauve;
        });
        return enDto(enregistre);
    }

    public FournisseurDto desactiver(String id, String motif) {
        String m = RegleTiers.motif(motif);
        Fournisseur enregistre = executeur.executer(() -> {
            Fournisseur c = charger(id);
            if (!c.isActif()) {
                return c;
            }
            List<String> blocages = liens.liensFournisseur(id);
            if (!blocages.isEmpty()) {
                throw ReferentielTiersException.tiersUtilise("Fournisseur " + c.getCode() + " encore utilisé : "
                        + String.join(" ; ", blocages) + ". Désactivation refusée.");
            }
            Fournisseur avant = c.toBuilder().build();
            c.setActif(false);
            c.setMotifDesactivation(m);
            c.setUpdatedAt(LocalDateTime.now());
            Fournisseur sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET, id, c.getCode(), avant, sauve, m);
            return sauve;
        });
        return enDto(enregistre);
    }

    public FournisseurDto reactiver(String id) {
        Fournisseur enregistre = executeur.executer(() -> {
            Fournisseur c = charger(id);
            if (c.isActif()) {
                return c;
            }
            Fournisseur avant = c.toBuilder().build();
            c.setActif(true);
            c.setMotifDesactivation(null);
            c.setUpdatedAt(LocalDateTime.now());
            Fournisseur sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, c.getCode(), avant, sauve, "réactivation");
            return sauve;
        });
        return enDto(enregistre);
    }

    /** Champs saisis, contrôlés : raison sociale obligatoire, NINEA et raison sociale uniques. */
    private void appliquer(FournisseurDto dto, Fournisseur c) {
        String raison = RegleTiers.obligatoire(dto.getRaisonSociale(), "Raison sociale");
        String normalisee = RegleTiers.raisonSociale(raison);
        String ninea = RegleTiers.ninea(dto.getNinea());
        for (Fournisseur autre : repository.findByRaisonSocialeNormalisee(normalisee)) {
            if (!autre.getId().equals(c.getId())) {
                throw ReferentielTiersException.doublon("Un fournisseur porte déjà cette raison sociale : " + autre.getCode());
            }
        }
        if (ninea != null) {
            for (Fournisseur autre : repository.findByNinea(ninea)) {
                if (!autre.getId().equals(c.getId())) {
                    throw ReferentielTiersException.doublon("Un fournisseur porte déjà ce NINEA : " + autre.getCode());
                }
            }
        }
        c.setRaisonSociale(raison);
        c.setRaisonSocialeNormalisee(normalisee);
        c.setNinea(ninea);
        String condition = RegleTiers.vide(dto.getConditionPaiement());
        if (condition != null && !listes.estValable(LISTE_CONDITIONS, condition, listes.aujourdhui())) {
            throw new IllegalArgumentException("Condition de paiement inconnue ou clôturée : " + condition);
        }
        c.setConditionPaiement(condition);
        c.setAdresse(RegleTiers.vide(dto.getAdresse()));
        c.setVille(RegleTiers.vide(dto.getVille()));
        c.setContacts(RegleTiers.contacts(dto.getContacts()));
        c.setRemarque(RegleTiers.vide(dto.getRemarque()));
    }

    private FournisseurDto enDto(Fournisseur f) {
        return enDto(List.of(f)).get(0);
    }

    /** Libellés des conditions de paiement résolus une fois par liste. */
    private List<FournisseurDto> enDto(List<Fournisseur> fournisseurs) {
        java.util.Map<String, String> libelles = listes.libelles(LISTE_CONDITIONS);
        return fournisseurs.stream().map(f -> FournisseurDto.de(f, libelles.get(f.getConditionPaiement()))).toList();
    }

    private Fournisseur charger(String id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Fournisseur introuvable : " + id));
    }
}
