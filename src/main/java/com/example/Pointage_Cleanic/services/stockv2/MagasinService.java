package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Dto.stockv2.MagasinDto;
import com.example.Pointage_Cleanic.entities.stockv2.Magasin;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.exception.StockConflitException;
import com.example.Pointage_Cleanic.repositories.stockv2.MagasinRepository;
import com.example.Pointage_Cleanic.repositories.terrain.SiteClientRepository;
import com.example.Pointage_Cleanic.services.parametres.ListeChoixService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Référentiel des magasins (lot 1 / 1e, D8, Q5), tenu par le Stock ({@code stock.catalogue}).
 * Règle : {@code DEPORTE} ⇔ {@code siteId} (site client connu) ; type pris dans la liste
 * {@code stock.typesMagasin} ; code unique (409). Pas de suppression : désactivation motivée.
 */
@Service
@RequiredArgsConstructor
public class MagasinService {

    public static final String LISTE_TYPES = "stock.typesMagasin";
    public static final String TYPE_DEPORTE = "DEPORTE";
    static final int MOTIF_MINIMUM = 10;

    private final MagasinRepository repository;
    private final SiteClientRepository sites;
    private final ListeChoixService listes;
    private final MongoTemplate mongoTemplate;

    /** Magasins triés par code ; {@code actif} et {@code type} facultatifs. */
    public List<MagasinDto> lister(Boolean actif, String type) {
        Query query = new Query().with(Sort.by("code"));
        if (actif != null) {
            query.addCriteria(Criteria.where("actif").is(actif));
        }
        if (type != null && !type.isBlank()) {
            query.addCriteria(Criteria.where("type").is(type));
        }
        return enDto(mongoTemplate.find(query, Magasin.class));
    }

    public MagasinDto parId(String id) {
        return enDto(List.of(charger(id))).get(0);
    }

    public MagasinDto creer(MagasinDto dto) {
        String code = dto.getCode() == null ? "" : dto.getCode().strip();
        if (code.isEmpty()) {
            throw new IllegalArgumentException("Code du magasin obligatoire");
        }
        if (repository.existsByCode(code)) {
            throw new StockConflitException("Code de magasin déjà utilisé : " + code);
        }
        controler(dto);
        LocalDateTime maintenant = LocalDateTime.now();
        Magasin m = Magasin.builder().code(code).libelle(dto.getLibelle().strip()).type(dto.getType())
                .siteId(vide(dto.getSiteId())).remarque(dto.getRemarque()).actif(true)
                .createdAt(maintenant).updatedAt(maintenant).build();
        return parId(repository.save(m).getId());
    }

    /** Modification : libellé, type, site, remarque ; le code ne change pas. */
    public MagasinDto modifier(String id, MagasinDto dto) {
        Magasin m = charger(id);
        controler(dto);
        m.setLibelle(dto.getLibelle().strip());
        m.setType(dto.getType());
        m.setSiteId(vide(dto.getSiteId()));
        m.setRemarque(dto.getRemarque());
        m.setUpdatedAt(LocalDateTime.now());
        return parId(repository.save(m).getId());
    }

    public MagasinDto desactiver(String id, String motif) {
        String texte = motif == null ? "" : motif.strip();
        if (texte.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        Magasin m = charger(id);
        if (m.isActif()) {
            m.setActif(false);
            m.setMotifDesactivation(texte);
            m.setUpdatedAt(LocalDateTime.now());
            repository.save(m);
        }
        return parId(id);
    }

    public MagasinDto reactiver(String id) {
        Magasin m = charger(id);
        if (!m.isActif()) {
            m.setActif(true);
            m.setMotifDesactivation(null);
            m.setUpdatedAt(LocalDateTime.now());
            repository.save(m);
        }
        return parId(id);
    }

    /** Libellé et type de la liste ; DEPORTE ⇔ site client connu (400 sinon). */
    private void controler(MagasinDto dto) {
        if (dto.getLibelle() == null || dto.getLibelle().isBlank()) {
            throw new IllegalArgumentException("Libellé du magasin obligatoire");
        }
        if (dto.getType() == null || !listes.estValable(LISTE_TYPES, dto.getType(), listes.aujourdhui())) {
            throw new IllegalArgumentException("Type de magasin inconnu ou clôturé : " + dto.getType());
        }
        String siteId = vide(dto.getSiteId());
        if (TYPE_DEPORTE.equals(dto.getType())) {
            if (siteId == null) {
                throw new IllegalArgumentException("Un magasin déporté est sur un site client : siteId obligatoire");
            }
            if (!sites.existsById(siteId)) {
                throw new IllegalArgumentException("Site introuvable : " + siteId);
            }
        } else if (siteId != null) {
            throw new IllegalArgumentException("Seul un magasin déporté porte un site (type " + dto.getType() + ")");
        }
    }

    private Magasin charger(String id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Magasin introuvable : " + id));
    }

    /** DTO, type et site résolus en lot (une requête pour les sites). */
    private List<MagasinDto> enDto(List<Magasin> magasins) {
        Map<String, String> types = listes.libelles(LISTE_TYPES);
        List<String> siteIds = magasins.stream().map(Magasin::getSiteId).filter(Objects::nonNull).distinct().toList();
        Map<String, SiteClient> parSite = siteIds.isEmpty() ? Map.of()
                : sites.findAllById(siteIds).stream().collect(Collectors.toMap(SiteClient::getId, Function.identity()));
        return magasins.stream().map(m -> MagasinDto.builder().id(m.getId()).code(m.getCode()).libelle(m.getLibelle())
                .type(m.getType()).typeLibelle(types.get(m.getType())).siteId(m.getSiteId())
                .siteNom(m.getSiteId() == null || !parSite.containsKey(m.getSiteId()) ? null : parSite.get(m.getSiteId()).getNom())
                .actif(m.isActif()).motifDesactivation(m.getMotifDesactivation()).remarque(m.getRemarque())
                .build()).toList();
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.strip();
    }
}
