package com.example.Pointage_Cleanic.services.referentiels;

import com.example.Pointage_Cleanic.Dto.referentiels.ClientReferenceDto;
import com.example.Pointage_Cleanic.Dto.referentiels.ResolutionClientDto;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.services.tiers.RegleTiers;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lecture du référentiel client par les autres modules (lot 1 / 1f, D8) : un client se crée une
 * fois, au Commercial ({@code /api/commercial/clients}) ; le Terrain (site), le Stock (bon de
 * sortie, chantier) le lisent ici par identifiant et n'en gardent que des instantanés écrits par
 * le serveur. Aucune écriture.
 *
 * <p>Pas de périmètre : un client n'appartient à aucun site (ce sont ses sites qui sont filtrés).
 */
@Service
@RequiredArgsConstructor
public class ReferentielClientLecture {

    static final int TAILLE_MAX = 200;

    private final MongoTemplate mongoTemplate;

    /** Recherche côté serveur (code, raison sociale, NINEA), triée par raison sociale, 200 au plus. */
    public PageResponse<ClientReferenceDto> rechercher(String q, Boolean actif, int page, int size) {
        Query query = new Query().with(PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAILLE_MAX),
                Sort.by("raisonSociale").ascending()));
        critereRecherche(q).ifPresent(query::addCriteria);
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        List<ClientReferenceDto> contenu = mongoTemplate.find(query, Client.class).stream()
                .map(ClientReferenceDto::de).toList();
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), Client.class);
        return new PageResponse<>(contenu, total);
    }

    /** Critère de recherche partagé avec la liste du Commercial. */
    public static java.util.Optional<Criteria> critereRecherche(String q) {
        if (q == null || q.isBlank()) {
            return java.util.Optional.empty();
        }
        String motif = ".*" + Pattern.quote(q.strip()) + ".*";
        return java.util.Optional.of(new Criteria().orOperator(
                Criteria.where("code").regex(motif, "i"),
                Criteria.where("raisonSociale").regex(motif, "i"),
                Criteria.where("ninea").regex(motif, "i")));
    }

    /** Client par identifiant, sinon 404. */
    public ClientReferenceDto parId(String id) {
        Client c = id == null || id.isBlank() ? null : mongoTemplate.findById(id, Client.class);
        if (c == null) {
            throw new ResourceNotFoundException("Client introuvable : " + id);
        }
        return ClientReferenceDto.de(c);
    }

    /** Client lu par le serveur (validation d'un {@code clientId} reçu) ; 400 s'il est absent. */
    public Client charger(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            throw new IllegalArgumentException("clientId obligatoire");
        }
        Client c = mongoTemplate.findById(clientId, Client.class);
        if (c == null) {
            throw new IllegalArgumentException("Client introuvable : " + clientId);
        }
        return c;
    }

    /** Client actif lu par le serveur (nouvelle référence) ; 400 s'il est absent ou désactivé. */
    public Client chargerActif(String clientId) {
        Client c = charger(clientId);
        if (!c.isActif()) {
            throw new IllegalArgumentException("Client désactivé : " + c.getCode());
        }
        return c;
    }

    /**
     * Rattachement d'une raison sociale à une fiche client active (règle du 17/12) : par raison
     * sociale normalisée, s'il n'y en a qu'une ; sinon rien n'est deviné.
     */
    public ResolutionClientDto resoudre(String raisonSociale) {
        String normalisee = RegleTiers.raisonSociale(raisonSociale);
        if (normalisee.isEmpty()) {
            return new ResolutionClientDto(ResolutionClientDto.Statut.AUCUN, 0, null);
        }
        List<Client> trouves = mongoTemplate.find(new Query(Criteria.where("raisonSocialeNormalisee").is(normalisee)
                .and("actif").is(true)).limit(2), Client.class);
        return switch (trouves.size()) {
            case 0 -> new ResolutionClientDto(ResolutionClientDto.Statut.AUCUN, 0, null);
            case 1 -> new ResolutionClientDto(ResolutionClientDto.Statut.UNIQUE, 1, ClientReferenceDto.de(trouves.get(0)));
            default -> new ResolutionClientDto(ResolutionClientDto.Statut.PLUSIEURS, trouves.size(), null);
        };
    }

    /** Contrat client lu par le serveur (fiche site) ; 400 s'il est absent. */
    public ContratClient chargerContrat(String contratId) {
        ContratClient c = contratId == null || contratId.isBlank() ? null : mongoTemplate.findById(contratId, ContratClient.class);
        if (c == null) {
            throw new IllegalArgumentException("Contrat client introuvable : " + contratId);
        }
        return c;
    }

    /** Clients en une requête (listes : noms résolus en lot), par identifiant. */
    public Map<String, Client> clients(Collection<String> ids) {
        List<String> uniques = ids == null ? List.of() : ids.stream().filter(Objects::nonNull).distinct().toList();
        if (uniques.isEmpty()) {
            return Map.of();
        }
        return mongoTemplate.find(new Query(Criteria.where("_id").in(uniques)), Client.class).stream()
                .collect(Collectors.toMap(Client::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }
}
