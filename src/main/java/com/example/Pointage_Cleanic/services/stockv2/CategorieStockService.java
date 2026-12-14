package com.example.Pointage_Cleanic.services.stockv2;

import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.Dto.stockv2.CategoriePayload;
import com.example.Pointage_Cleanic.Dto.stockv2.CategorieStockDto;
import com.example.Pointage_Cleanic.Mapper.stockv2.CategorieStockMapper;
import com.example.Pointage_Cleanic.entities.stockv2.CategorieStock;
import com.example.Pointage_Cleanic.exception.EntiteReferenceeException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.stockv2.CategorieStockRepository;
import com.example.Pointage_Cleanic.repositories.stockv2.ProduitStockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CategorieStockService {

    private final CategorieStockRepository repository;
    private final HabilitationStock habilitation;
    private final ProduitStockRepository produitRepository;
    private final CategorieStockMapper mapper;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journalAudit;

    static final String OBJET_AUDIT = "CATEGORIE_ARTICLE";
    static final int MOTIF_MINIMUM = 10;

    public List<CategorieStockDto> racines() {
        return repository.findByParentIdIsNull().stream().map(this::toDtoEnrichi).toList();
    }

    public List<CategorieStockDto> enfants(String parentId) {
        return repository.findByParentId(parentId).stream().map(this::toDtoEnrichi).toList();
    }

    public List<CategorieStockDto> liste() {
        return repository.findAll(Sort.by("libelle").ascending()).stream().map(this::toDtoEnrichi).toList();
    }

    public CategorieStockDto getById(String id) {
        return toDtoEnrichi(loadOrThrow(id));
    }

    public CategorieStockDto create(CategoriePayload payload) {
        if (payload.getLibelle() == null || payload.getLibelle().isBlank()) {
            throw new IllegalArgumentException("Le libellé de la catégorie est obligatoire");
        }
        CategorieStock entity = CategorieStock.builder()
                .libelle(payload.getLibelle().trim())
                .parentId(normalise(payload.getParentId()))
                .niveau(calculerNiveau(normalise(payload.getParentId())))
                .description(payload.getDescription())
                .actif(true)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        return toDtoEnrichi(repository.save(entity));
    }

    public CategorieStockDto update(String id, CategoriePayload payload) {
        CategorieStock entity = loadOrThrow(id);
        if (payload.getLibelle() != null && !payload.getLibelle().isBlank()) {
            entity.setLibelle(payload.getLibelle().trim());
        }
        String parentId = normalise(payload.getParentId());
        if (parentId != null && parentId.equals(id)) {
            throw new IllegalArgumentException("Une catégorie ne peut pas être son propre parent");
        }
        entity.setParentId(parentId);
        entity.setNiveau(calculerNiveau(parentId));
        entity.setDescription(payload.getDescription());
        entity.setUpdatedAt(LocalDateTime.now());
        return toDtoEnrichi(repository.save(entity));
    }

    /**
     * Une catégorie ne se supprime pas (lot 1 / 1e, D4) : elle se désactive, avec un motif tracé.
     * Refusée tant qu'elle a une sous-catégorie ou un article actifs (409).
     */
    public CategorieStockDto desactiver(String id, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MINIMUM) {
            throw new IllegalArgumentException("Motif obligatoire (au moins " + MOTIF_MINIMUM + " caractères)");
        }
        CategorieStock c = executeur.executer(() -> {
            CategorieStock entity = loadOrThrow(id);
            if (!entity.isActif()) {
                return entity;
            }
            long enfants = repository.findByParentId(id).stream().filter(CategorieStock::isActif).count();
            long articles = produitRepository.countByCategorieIdAndActifTrue(id);
            if (enfants > 0 || articles > 0) {
                throw new EntiteReferenceeException("Catégorie encore utilisée (" + enfants
                        + " sous-catégorie(s) active(s), " + articles + " article(s) actif(s)) : désactivation refusée");
            }
            CategorieStock avant = entity.toBuilder().build();
            entity.setActif(false);
            entity.setMotifDesactivation(m);
            entity.setUpdatedAt(LocalDateTime.now());
            CategorieStock enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.DESACTIVATION, OBJET_AUDIT, id, entity.getLibelle(), avant, enregistre, m);
            return enregistre;
        });
        return toDtoEnrichi(c);
    }

    public CategorieStockDto reactiver(String id) {
        CategorieStock c = executeur.executer(() -> {
            CategorieStock entity = loadOrThrow(id);
            if (entity.isActif()) {
                return entity;
            }
            CategorieStock avant = entity.toBuilder().build();
            entity.setActif(true);
            entity.setMotifDesactivation(null);
            entity.setUpdatedAt(LocalDateTime.now());
            CategorieStock enregistre = repository.save(entity);
            journalAudit.enregistrer(ActionAudit.MODIFICATION, OBJET_AUDIT, id, entity.getLibelle(), avant, enregistre,
                    "réactivation");
            return enregistre;
        });
        return toDtoEnrichi(c);
    }

    /** Résout ou crée une catégorie racine par libellé (utilisé par l'import bulk). */
    public CategorieStock resoudreOuCreerParLibelle(String libelle) {
        if (libelle == null || libelle.isBlank()) {
            return null;
        }
        String cible = libelle.trim();
        return repository.findAll().stream()
                .filter(c -> cible.equalsIgnoreCase(c.getLibelle()))
                .findFirst()
                .orElseGet(() -> repository.save(CategorieStock.builder()
                        .libelle(cible)
                        .parentId(null)
                        .niveau(0)
                        .actif(true)
                        .createdAt(LocalDateTime.now())
                        .updatedAt(LocalDateTime.now())
                        .build()));
    }

    public CategorieStock loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Catégorie introuvable : " + id));
    }

    private int calculerNiveau(String parentId) {
        if (parentId == null) {
            return 0;
        }
        CategorieStock parent = repository.findById(parentId)
                .orElseThrow(() -> new IllegalArgumentException("Catégorie parente introuvable : " + parentId));
        return parent.getNiveau() + 1;
    }

    private String normalise(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    private CategorieStockDto toDtoEnrichi(CategorieStock entity) {
        CategorieStockDto dto = mapper.toDto(entity);
        dto.setNbEnfants((int) repository.countByParentId(entity.getId()));
        dto.setNbProduits((int) produitRepository.countByCategorieId(entity.getId()));
        return dto;
    }
}
