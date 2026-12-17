package com.example.Pointage_Cleanic.services.commercial;

import com.example.Pointage_Cleanic.Dto.commercial.ClientDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.Enum.commercial.StatutClient;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.exception.ReferentielTiersException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.commercial.ClientRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.referentiels.LiensTiers;
import com.example.Pointage_Cleanic.services.referentiels.ReferentielClientLecture;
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
 * Fiches client (lot 1 / 1f, D8, CDC §9.1), tenues par le Commercial ({@code commercial.clients}).
 * Code attribué par le serveur ; NINEA et raison sociale normalisée uniques (409 {@code DOUBLON}) ;
 * désactivation motivée, refusée si le client est encore utilisé (409 {@code TIERS_UTILISE}).
 * Chaque écriture est tracée au journal d'audit, dans sa transaction.
 */
@Service
@RequiredArgsConstructor
public class ClientService {

    static final String OBJET = "CLIENT";
    static final int TAILLE_MAX = 200;

    private final ClientRepository repository;
    private final MongoTemplate mongoTemplate;
    private final CodesTiers codes;
    private final LiensTiers liens;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journalAudit;

    public PageResponse<ClientDto> lister(String q, StatutClient statut, Boolean actif, int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAILLE_MAX),
                Sort.by("raisonSociale").ascending()));
        ReferentielClientLecture.critereRecherche(q).ifPresent(query::addCriteria);
        if (statut != null) {
            query.addCriteria(Criteria.where("statut").is(statut));
        }
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        List<ClientDto> contenu = mongoTemplate.find(query, Client.class).stream().map(ClientDto::de).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), Client.class);
        return new PageResponse<>(contenu, total);
    }

    public ClientDto parId(String id) {
        return ClientDto.de(charger(id));
    }

    public ClientDto creer(ClientDto dto) {
        Client enregistre = executeur.executer(() -> {
            LocalDateTime maintenant = LocalDateTime.now();
            Client c = Client.builder().actif(true).createdAt(maintenant).updatedAt(maintenant).build();
            appliquer(dto, c);
            c.setStatut(dto.getStatut() == null ? StatutClient.PROSPECT : dto.getStatut());
            c.setCode(codes.suivant(CodesTiers.CLIENT));
            Client sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.CREATION, OBJET, sauve.getId(), sauve.getCode(), null, sauve, null);
            return sauve;
        });
        return ClientDto.de(enregistre);
    }

    /** Modification de la fiche ; le code ne change pas, l'état actif non plus. */
    public ClientDto modifier(String id, ClientDto dto) {
        Client enregistre = executeur.executer(() -> {
            Client c = charger(id);
            if (dto.getVersion() != null && !Objects.equals(dto.getVersion(), c.getVersion())) {
                throw new org.springframework.dao.OptimisticLockingFailureException(
                        "Le client a été modifié entre-temps : rechargez la fiche");
            }
            Client avant = c.toBuilder().build();
            appliquer(dto, c);
            if (dto.getStatut() != null) {
                c.setStatut(dto.getStatut());
            }
            c.setUpdatedAt(LocalDateTime.now());
            Client sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, c.getCode(), avant, sauve, null);
            return sauve;
        });
        return ClientDto.de(enregistre);
    }

    public ClientDto desactiver(String id, String motif) {
        String m = RegleTiers.motif(motif);
        Client enregistre = executeur.executer(() -> {
            Client c = charger(id);
            if (!c.isActif()) {
                return c;
            }
            List<String> blocages = liens.liensClient(id);
            if (!blocages.isEmpty()) {
                throw ReferentielTiersException.tiersUtilise("Client " + c.getCode() + " encore utilisé : "
                        + String.join(" ; ", blocages) + ". Désactivation refusée.");
            }
            Client avant = c.toBuilder().build();
            c.setActif(false);
            c.setMotifDesactivation(m);
            c.setUpdatedAt(LocalDateTime.now());
            Client sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET, id, c.getCode(), avant, sauve, m);
            return sauve;
        });
        return ClientDto.de(enregistre);
    }

    public ClientDto reactiver(String id) {
        Client enregistre = executeur.executer(() -> {
            Client c = charger(id);
            if (c.isActif()) {
                return c;
            }
            Client avant = c.toBuilder().build();
            c.setActif(true);
            c.setMotifDesactivation(null);
            c.setUpdatedAt(LocalDateTime.now());
            Client sauve = repository.save(c);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET, id, c.getCode(), avant, sauve, "réactivation");
            return sauve;
        });
        return ClientDto.de(enregistre);
    }

    /** Champs saisis, contrôlés : raison sociale obligatoire, NINEA et raison sociale uniques. */
    private void appliquer(ClientDto dto, Client c) {
        String raison = RegleTiers.obligatoire(dto.getRaisonSociale(), "Raison sociale");
        String normalisee = RegleTiers.raisonSociale(raison);
        String ninea = RegleTiers.ninea(dto.getNinea());
        for (Client autre : repository.findByRaisonSocialeNormalisee(normalisee)) {
            if (!autre.getId().equals(c.getId())) {
                throw ReferentielTiersException.doublon("Un client porte déjà cette raison sociale : " + autre.getCode());
            }
        }
        if (ninea != null) {
            for (Client autre : repository.findByNinea(ninea)) {
                if (!autre.getId().equals(c.getId())) {
                    throw ReferentielTiersException.doublon("Un client porte déjà ce NINEA : " + autre.getCode());
                }
            }
        }
        c.setRaisonSociale(raison);
        c.setRaisonSocialeNormalisee(normalisee);
        c.setNinea(ninea);
        c.setSecteur(RegleTiers.vide(dto.getSecteur()));
        c.setRegistreCommerce(RegleTiers.vide(dto.getRegistreCommerce()));
        c.setAdresse(RegleTiers.vide(dto.getAdresse()));
        c.setVille(RegleTiers.vide(dto.getVille()));
        c.setContacts(RegleTiers.contacts(dto.getContacts()));
        c.setRemarque(RegleTiers.vide(dto.getRemarque()));
    }

    private Client charger(String id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Client introuvable : " + id));
    }
}
