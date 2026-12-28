package com.example.Pointage_Cleanic.services.rh;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import com.example.Pointage_Cleanic.security.masquage.ProtectionChampsSensibles;
import com.example.Pointage_Cleanic.Dto.rh.AffectationSiteDto;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeBulkImportRequest;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeBulkImportResponse;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeBulkLigneDto;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeDto;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeImportError;
import com.example.Pointage_Cleanic.Dto.rh.DossierEmployeStatutRequest;
import com.example.Pointage_Cleanic.Dto.rh.EnfantEmployeDto;
import com.example.Pointage_Cleanic.Enum.rh.JoursTravail;
import com.example.Pointage_Cleanic.Enum.rh.SituationMatrimoniale;
import com.example.Pointage_Cleanic.Enum.rh.StatutDossierEmploye;
import com.example.Pointage_Cleanic.Enum.StrategieErreursImport;
import com.example.Pointage_Cleanic.Mapper.rh.DossierEmployeMapper;
import com.example.Pointage_Cleanic.entities.rh.AffectationSite;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.rh.EnfantEmploye;
import com.example.Pointage_Cleanic.exception.AffectationInvalideException;
import com.example.Pointage_Cleanic.exception.BulkInsertPartialFailureException;
import com.example.Pointage_Cleanic.exception.EmployeAlreadyExistsException;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.rh.DossierEmployeRepository;
import com.example.Pointage_Cleanic.util.AffectationSiteUtils;
import com.example.Pointage_Cleanic.util.EnfantEmployeUtils;
import com.example.Pointage_Cleanic.util.SiteAffecteUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.support.PageableExecutionUtils;
import com.example.Pointage_Cleanic.services.parametres.DefinitionsParametres;
import com.example.Pointage_Cleanic.services.parametres.ParametreService;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class DossierEmployeService {

    private final DossierEmployeRepository dossierEmployeRepository;
    private final DossierEmployeMapper mapper;
    private final ProtectionChampsSensibles protection;
    private final com.example.Pointage_Cleanic.security.FiltrePerimetre perimetre;
    private final MongoTemplate mongoTemplate;
    /**
     * Horloge d'{@code Africa/Dakar} ({@code configurations.TimeConfig}). Deux règles en
     * dépendent — « une affectation est-elle close ? » et « cette date de naissance
     * d'enfant est-elle dans le futur ? » — et toutes deux se tranchent par rapport à une
     * date : la figer en dur les rendrait fausses hors Dakar et intestables.
     */
    private final Clock clock;
    private final com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel executeur;
    private final com.example.Pointage_Cleanic.services.evenements.EvenementPublisher evenements;

    /** Paramètres datés (lot 1 / 1c) : taille maximale d'un import en masse ({@code rh.import.bulkMaxSize}). */
    private final ParametreService parametres;

    /** Référentiel site (lot 1 / 1d, §3.2) : rattachement des affectations par {@code siteId}. */
    private final com.example.Pointage_Cleanic.services.referentiels.ResolutionSites resolutionSites;

    /** 1d-2 : nom du supérieur résolu à la lecture, id du supérieur contrôlé à l'écriture. */
    private final NomsSuperieurs nomsSuperieurs;
    private final FichierService fichiers;

    /** Borne de garde sur la taille du sous-document enfants. */
    private static final int MAX_ENFANTS = 20;

    // agentId = code agent 4 chiffres, clé du pointage
    private static final java.util.regex.Pattern AGENT_ID_PATTERN =
            java.util.regex.Pattern.compile("^\\d{4}$");

    public Page<DossierEmployeDto> list(int page, int size, String q, String departement,
                                        String site, String poste, String statut) {
        Pageable pageable = PageRequest.of(page, size);
        List<Criteria> criterias = new ArrayList<>();

        if (q != null && !q.isBlank()) {
            criterias.add(new Criteria().orOperator(
                    Criteria.where("nom").regex(q, "i"),
                    Criteria.where("prenom").regex(q, "i"),
                    Criteria.where("matricule").regex(q, "i"),
                    Criteria.where("email").regex(q, "i")
            ));
        }
        if (departement != null && !departement.isBlank()) {
            criterias.add(Criteria.where("departement").regex("^" + departement + "$", "i"));
        }
        if (site != null && !site.isBlank()) {
            // Sous-chaîne insensible à la casse (et non plus ancrée ^…$) pour
            // matcher un employé multi-sites dont le siteAffecte concatène
            // plusieurs sites (ex. "Sacré-Coeur - Point E" trouvé par "Point E").
            criterias.add(Criteria.where("siteAffecte").regex(java.util.regex.Pattern.quote(site), "i"));
        }
        if (poste != null && !poste.isBlank()) {
            criterias.add(Criteria.where("poste").regex(poste, "i"));
        }
        if (statut != null && !statut.isBlank()) {
            criterias.add(Criteria.where("statut").is(StatutDossierEmploye.valueOf(statut)));
        }

        // Périmètre du compte (lot 1 / 1g, D9) : vide = tous les employés.
        perimetre.critereEmployes().ifPresent(criterias::add);

        Query query = new Query();
        if (!criterias.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(criterias.toArray(new Criteria[0])));
        }
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), DossierEmploye.class);
        query.with(pageable);
        List<DossierEmploye> results = mongoTemplate.find(query, DossierEmploye.class);

        // 1d-2 : noms des supérieurs de la page résolus en une seule requête.
        Map<String, String> nomsSup = nomsSuperieurs.nomsDesSuperieursDe(results);
        return PageableExecutionUtils.getPage(results, pageable, () -> total)
                .map(d -> toDtoWithUrl(d, nomsSup));
    }

    public DossierEmployeDto getById(String id) {
        DossierEmploye d = requireById(id);
        if (!perimetre.employeVisible(d)) {
            throw new ResourceNotFoundException("Dossier employé introuvable : " + id);
        }
        return toDtoWithUrl(d);
    }

    public DossierEmployeDto create(DossierEmployeDto dto, MultipartFile photo) throws IOException {
        if (dto.getMatricule() == null || dto.getMatricule().isBlank()) {
            throw new IllegalArgumentException("Le matricule est obligatoire");
        }
        if (dossierEmployeRepository.existsByMatricule(dto.getMatricule())) {
            throw new EmployeAlreadyExistsException("Un dossier existe déjà avec le matricule " + dto.getMatricule());
        }
        validerAgentId(dto.getAgentId());
        if (dossierEmployeRepository.existsByAgentId(dto.getAgentId())) {
            throw new EmployeAlreadyExistsException("Un dossier existe déjà avec l'agentId " + dto.getAgentId());
        }
        validerCoherenceDureeEssai(dto.getStatut(), dto.getDureeEssaiMois());
        validerCoherenceNombreEnfants(dto.getSituationMatrimoniale(), dto.getNombreEnfants());
        validerJoursTravail(dto.getJoursTravail());

        validerCoherenceEnfants(dto.getEnfants());
        nomsSuperieurs.verifier(dto.getSuperieurHierarchiqueId(), null);

        protection.proteger(dto, null);
        DossierEmploye entity = mapper.toEntity(dto);
        horodaterCode(entity);
        nettoyerChampsOptionnels(entity);
        normaliserTelephone(entity);
        appliquerAffectations(entity, dto);
        appliquerEnfants(entity, dto);

        entity.setId(new org.bson.types.ObjectId().toHexString());
        DossierEmploye saved = enregistrer(entity, null, changementPhoto(photo));
        return toDtoWithUrl(saved);
    }

    public DossierEmployeDto update(String id, DossierEmployeDto dto, MultipartFile photo) throws IOException {
        DossierEmploye existing = requireById(id);
        StatutDossierEmploye statutAvant = existing.getStatut();

        if (dto.getMatricule() != null && !dto.getMatricule().equals(existing.getMatricule())
                && dossierEmployeRepository.existsByMatricule(dto.getMatricule())) {
            throw new EmployeAlreadyExistsException("Un dossier existe déjà avec le matricule " + dto.getMatricule());
        }

        if (dto.getAgentId() != null) {
            validerAgentId(dto.getAgentId());
            if (!dto.getAgentId().equals(existing.getAgentId())
                    && dossierEmployeRepository.existsByAgentId(dto.getAgentId())) {
                throw new EmployeAlreadyExistsException("Un dossier existe déjà avec l'agentId " + dto.getAgentId());
            }
        }

        // Validation de la valeur entrante avant le merge (null = ignoré par le
        // merge null-safe → valeur existante conservée, pas de validation requise).
        validerJoursTravail(dto.getJoursTravail());
        validerCoherenceEnfants(dto.getEnfants());
        nomsSuperieurs.verifier(dto.getSuperieurHierarchiqueId(), existing.getId());

        // Capturé AVANT le merge, qui écrase l'ancien code.
        boolean codeChange = dto.getAgentId() != null && !dto.getAgentId().equals(existing.getAgentId());

        protection.proteger(dto, existing);
        mapper.updateEntityFromDto(dto, existing);
        if (codeChange) {
            horodaterCode(existing);
        }
        // Règles de cohérence post-mise-à-jour
        validerCoherenceDureeEssai(existing.getStatut(), existing.getDureeEssaiMois());
        validerCoherenceNombreEnfants(existing.getSituationMatrimoniale(), existing.getNombreEnfants());
        nettoyerChampsOptionnels(existing);
        normaliserTelephone(existing);
        // ⚠ Ici, et ici seulement, l'ancienne liste (le mapper l'ignore) et la
        // nouvelle coexistent : c'est le seul point où la perte est détectable.
        verifierAffectationsClosesConservees(existing.getAffectations(), dto.getAffectations());
        // Remplacement complet des affectations (le mapper les a ignorées) +
        // re-dérivation de siteAffecte.
        appliquerAffectations(existing, dto);
        appliquerEnfants(existing, dto);

        DossierEmploye saved = enregistrer(existing, statutAvant, changementPhoto(photo));
        return toDtoWithUrl(saved);
    }

    public void delete(String id) {
        DossierEmploye existing = requireById(id);
        dossierEmployeRepository.delete(existing);
    }

    public DossierEmployeDto updateStatut(String id, DossierEmployeStatutRequest request) {
        DossierEmploye existing = requireById(id);
        StatutDossierEmploye statutAvant = existing.getStatut();

        existing.setStatut(request.getStatut());
        if (request.getDateSortie() != null) {
            existing.setDateSortie(request.getDateSortie());
        }
        if (request.getStatut() == StatutDossierEmploye.EN_PERIODE_ESSAI) {
            existing.setDureeEssaiMois(request.getDureeEssaiMois());
            if (existing.getDureeEssaiMois() == null) {
                throw new IllegalArgumentException("dureeEssaiMois est obligatoire pour le statut EN_PERIODE_ESSAI");
            }
        } else {
            existing.setDureeEssaiMois(null);
        }

        DossierEmploye saved = enregistrer(existing, statutAvant);
        return toDtoWithUrl(saved);
    }

    /**
     * Enregistre le dossier ; s'il passe au statut SORTI, publie {@code EMPLOYE_SORTI} dans la même
     * transaction (lot 1 / 1g, F010) : le compte est désactivé le jour de la sortie (consommateur
     * {@code DesactivationCompteSortieConsommateur}, règle 3 : le module RH n'écrit pas les comptes).
     */
    private DossierEmploye enregistrer(DossierEmploye dossier, StatutDossierEmploye statutAvant) {
        return enregistrer(dossier, statutAvant, FichierService.ChangementPlace.AUCUN);
    }

    /**
     * Même chose avec la photo (lot 1 / 1i) : son contenu est déjà dans GridFS, sa métadonnée est
     * posée dans la transaction du dossier.
     */
    private DossierEmploye enregistrer(DossierEmploye dossier, StatutDossierEmploye statutAvant,
                                       FichierService.ChangementPlace photo) {
        boolean sortie = statutAvant != StatutDossierEmploye.SORTI && dossier.getStatut() == StatutDossierEmploye.SORTI;
        if (!sortie && photo.aucun()) {
            return dossierEmployeRepository.save(dossier);
        }
        if (sortie && dossier.getDateSortie() == null) {
            dossier.setDateSortie(java.time.LocalDate.now(clock));
        }
        Long version = dossier.getVersion();
        String anciennePhoto = dossier.getPhotoFichierId();
        FichierService.ContenuPrepare reprise = photo == null || photo.aucun() ? null
                : fichiers.preparerReprise(dossier.getPhoto(), "photo", null, TypeProprietaireFichier.DOSSIER_EMPLOYE,
                dossier.getId(), photo);
        return executeur.executer(() -> {
            dossier.setVersion(version);
            FichierService.PlaceAppliquee p = fichiers.appliquer(photo, anciennePhoto,
                    TypeProprietaireFichier.DOSSIER_EMPLOYE, dossier.getId(), CategorieFichier.PHOTO, "photo",
                    "Photo retirée depuis la fiche du dossier");
            if (p.change()) {
                dossier.setPhotoFichierId(p.fichierId());
                if (fichiers.reprendreEtVider(dossier.getPhoto(), reprise, p, anciennePhoto,
                        TypeProprietaireFichier.DOSSIER_EMPLOYE, dossier.getId(), CategorieFichier.PHOTO, "photo",
                        "Photo retirée depuis la fiche du dossier")) {
                    dossier.setPhoto(null);
                }
            }
            DossierEmploye s = dossierEmployeRepository.save(dossier);
            if (!sortie) {
                return s;
            }
            evenements.publier(com.example.Pointage_Cleanic.services.evenements.TypesEvenement.EMPLOYE_SORTI,
                    "DossierEmploye", s.getId(), null,
                    java.util.Map.of("employeId", s.getId(), "dateSortie", s.getDateSortie().toString()));
            return s;
        });
    }

    /** Photo envoyée (déposée dans GridFS hors transaction) ; sans photo, rien ne change. */
    private FichierService.ChangementPlace changementPhoto(MultipartFile photo) {
        return photo == null || photo.isEmpty() ? FichierService.ChangementPlace.AUCUN
                : fichiers.changement(photo, false, CategorieFichier.PHOTO);
    }

    /** Photo du dossier (lot 1 / 1i : GridFS, ou octets d'avant la reprise 0055) ; vide sans photo. */
    public java.util.Optional<FichierService.Contenu> contenuPhoto(String id) {
        DossierEmploye d = requireById(id);
        return fichiers.place(d.getPhotoFichierId(), d.getPhoto(), TypeProprietaireFichier.DOSSIER_EMPLOYE,
                CategorieFichier.PHOTO);
    }

    public DossierEmploye requireById(String id) {
        return dossierEmployeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Dossier employé introuvable : " + id));
    }

    private DossierEmployeDto toDtoWithUrl(DossierEmploye entity) {
        DossierEmployeDto dto = toDtoWithUrl(entity, Map.of());
        dto.setSuperieurHierarchiqueNom(nomsSuperieurs.nom(entity.getSuperieurHierarchiqueId()));
        return dto;
    }

    /** {@code nomsSup} : noms des supérieurs déjà lus en lot ({@link NomsSuperieurs#noms}). */
    private DossierEmployeDto toDtoWithUrl(DossierEmploye entity, Map<String, String> nomsSup) {
        DossierEmployeDto dto = mapper.toDto(entity);
        if (entity.getSuperieurHierarchiqueId() != null) {
            dto.setSuperieurHierarchiqueNom(nomsSup.get(entity.getSuperieurHierarchiqueId()));
        }
        if (entity.getPhotoFichierId() != null || (entity.getPhoto() != null && entity.getPhoto().length > 0)) {
            // 1i : chemin réel de la route (l'ancien « /api/dossier-employe/… » n'existait pas).
            dto.setPhotoUrl("/api/gestion-personnel/employes/" + entity.getId() + "/photo");
        }
        return dto;
    }

    /**
     * Date d'attribution du code de pointage : posée à la création, à l'import et à chaque
     * changement de code. Jamais acceptée du client (ignorée par le mapper).
     */
    private void horodaterCode(DossierEmploye entity) {
        if (entity.getAgentId() == null || entity.getAgentId().isBlank()) return;
        entity.setDateCreationAgentId(LocalDateTime.now(clock));
        entity.setDateCreationAgentIdEstimee(false);
    }

    private void validerAgentId(String agentId) {
        if (agentId == null || agentId.isBlank()) {
            throw new IllegalArgumentException("L'agentId est obligatoire");
        }
        if (!AGENT_ID_PATTERN.matcher(agentId).matches()) {
            throw new IllegalArgumentException("L'agentId doit être composé d'exactement 4 chiffres");
        }
    }

    private void validerCoherenceDureeEssai(StatutDossierEmploye statut, Integer dureeEssaiMois) {
        if (statut == StatutDossierEmploye.EN_PERIODE_ESSAI && dureeEssaiMois == null) {
            throw new IllegalArgumentException("dureeEssaiMois est obligatoire pour le statut EN_PERIODE_ESSAI");
        }
    }

    private void validerCoherenceNombreEnfants(
            com.example.Pointage_Cleanic.Enum.rh.SituationMatrimoniale situation, Integer nombreEnfants) {
        if (nombreEnfants != null && nombreEnfants < 0) {
            throw new IllegalArgumentException("nombreEnfants doit être >= 0");
        }
    }

    /**
     * Enfants à charge : prénom et date de naissance obligatoires sur chaque ligne
     * transmise, date jamais dans le futur, liste bornée.
     *
     * <p>Aucun contrôle croisé avec la date de naissance du parent : il serait bloquant
     * sur les données historiques (dates approximatives, dossiers incomplets) pour un
     * gain nul — un tel écart ne fausse aucun droit.
     *
     * <p>Aucun contrôle de cohérence avec {@code nombreEnfants} non plus : le compteur
     * est <b>dérivé</b> de cette liste ({@link #appliquerEnfants}), un client qui
     * enverrait une valeur périmée n'a pas à recevoir une erreur pour autant.
     */
    private void validerCoherenceEnfants(List<EnfantEmployeDto> enfants) {
        if (enfants == null || enfants.isEmpty()) {
            return;
        }
        if (enfants.size() > MAX_ENFANTS) {
            throw new IllegalArgumentException(
                    "Un dossier ne peut pas porter plus de " + MAX_ENFANTS + " enfants");
        }
        LocalDate aujourdhui = LocalDate.now(clock);
        for (EnfantEmployeDto enfant : enfants) {
            if (enfant == null || enfant.getPrenom() == null || enfant.getPrenom().isBlank()) {
                throw new IllegalArgumentException("Le prénom de l'enfant est obligatoire");
            }
            if (enfant.getDateNaissance() == null) {
                throw new IllegalArgumentException(
                        "La date de naissance est obligatoire pour l'enfant " + enfant.getPrenom());
            }
            if (enfant.getDateNaissance().isAfter(aujourdhui)) {
                throw new IllegalArgumentException(
                        "La date de naissance de l'enfant " + enfant.getPrenom()
                                + " ne peut pas être dans le futur");
            }
        }
    }

    /**
     * Applique la liste d'enfants reçue et maintient {@code nombreEnfants} comme champ
     * dérivé.
     *
     * <p>⚠ {@code null} et liste vide ne veulent <b>pas</b> dire la même chose :
     * <ul>
     *   <li>{@code null} = champ non transmis (import bulk, clients antérieurs) ⇒ on ne
     *       touche à rien, ni à la liste ni au compteur. Sans cette branche, tout écrit
     *       par un ancien client effacerait les enfants du dossier.</li>
     *   <li>liste vide = le client a retiré toutes les lignes ⇒ la liste est bien vidée,
     *       mais {@code nombreEnfants} reste celui du payload (champ saisi manuellement),
     *       exactement comme avant l'existence de la liste. C'est ce qui permet à un
     *       dossier antérieur, dont les enfants ne sont pas encore datés, de conserver
     *       son seul compteur au fil des enregistrements.</li>
     * </ul>
     * Le compteur n'est donc <b>dérivé que d'une liste non vide</b>.
     */
    private void appliquerEnfants(DossierEmploye entity, DossierEmployeDto dto) {
        List<EnfantEmployeDto> enfants = dto.getEnfants();
        if (enfants == null) {
            return;
        }
        List<EnfantEmploye> entities = mapper.toEnfantEntities(enfants);
        EnfantEmployeUtils.assurerIds(entities);
        EnfantEmployeUtils.trierParNaissance(entities);
        entity.setEnfants(entities);
        if (!entities.isEmpty()) {
            entity.setNombreEnfants(entities.size());
        }
    }

    /**
     * Valide que {@code joursTravail}, s'il est présent, appartient à l'ensemble
     * des valeurs de {@link JoursTravail} ({@code LUN_VEN, LUN_SAM, LUN_DIM}).
     * Champ optionnel / nullable (rétro-compat) : {@code null}/blank est accepté.
     * <p>
     * ⚠ {@code PERSONNALISE} est refusé <b>à ce niveau</b> : le marqueur désigne la liste
     * {@code joursSemaine} d'une <i>affectation</i>, et au niveau du dossier il ne désigne
     * rien. la migration {@code 0008} ({@code AffectationSiteBackfillMigration}) le recopierait alors sur des affectations
     * dépourvues de liste, qui basculeraient toutes en échelon permissif — silencieusement.
     */
    private void validerJoursTravail(String joursTravail) {
        if (joursTravail == null || joursTravail.isBlank()) return;
        if (!estJoursTravailValide(joursTravail)) {
            throw new IllegalArgumentException(
                    "joursTravail invalide : " + joursTravail
                            + " (valeurs autorisées : LUN_VEN, LUN_SAM, LUN_DIM)");
        }
        if (estMarqueurPersonnalise(joursTravail)) {
            throw new IllegalArgumentException(
                    "joursTravail = PERSONNALISE ne vaut que pour une affectation site "
                            + "(il désigne sa liste joursSemaine), pas pour le dossier employé");
        }
    }

    /**
     * {@code joursTravail} vaut-il le marqueur de jours explicites ?
     * <p>
     * ⚠ Volontairement <b>hors</b> de {@link #estJoursTravailValide}, qui doit rester
     * l'oracle brut de l'enum : il sert aussi à {@link #validerAffectation}, où
     * {@code PERSONNALISE} est parfaitement légitime.
     */
    private boolean estMarqueurPersonnalise(String joursTravail) {
        return joursTravail != null
                && JoursTravail.PERSONNALISE.name().equals(joursTravail.trim());
    }

    private boolean estJoursTravailValide(String joursTravail) {
        try {
            JoursTravail.valueOf(joursTravail);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /**
     * Téléphone au format E.164 {@code +221…} (lot 1 / 1d, décision du 09/12) : vide = aucun ; format
     * non reconnu = 400 ; numéro déjà porté par une autre fiche = 409 (index {@code telephone_unique}).
     */
    private void normaliserTelephone(DossierEmploye d) {
        String brut = d.getTelephone();
        var t = com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation.telephone(brut);
        switch (t.etat()) {
            case VIDE -> d.setTelephone(null);
            case NON_NORMALISABLE -> throw new IllegalArgumentException(MESSAGE_TELEPHONE_INVALIDE);
            case NORMALISE -> {
                d.setTelephone(t.valeur());
                Query autre = Query.query(Criteria.where("telephone").is(t.valeur()));
                if (d.getId() != null) {
                    autre.addCriteria(Criteria.where("_id").ne(d.getId()));
                }
                if (mongoTemplate.exists(autre, DossierEmploye.class)) {
                    throw new EmployeAlreadyExistsException("Ce numéro de téléphone est déjà celui d'une autre fiche du Personnel.");
                }
            }
        }
    }

    private static final String MESSAGE_TELEPHONE_INVALIDE = "Téléphone invalide : 9 chiffres commençant par 7 ou 3, "
            + "éventuellement précédés de +221 ou 00221.";

    private void nettoyerChampsOptionnels(DossierEmploye d) {
        if (d.getStatut() != StatutDossierEmploye.EN_PERIODE_ESSAI) {
            d.setDureeEssaiMois(null);
        }
        // nombreEnfants n'est PAS remis à null hors MARIE : un divorcé, un veuf ou un
        // célibataire peuvent avoir des enfants. Seule la borne >= 0 est contrôlée
        // (validerCoherenceNombreEnfants).
    }

    // =========================================================================
    //  Affectations multi-sites + dérivation siteAffecte
    // =========================================================================

    /**
     * Applique les affectations reçues et maintient {@code siteAffecte} comme
     * champ dérivé (source de vérité serveur).
     * <ul>
     *   <li>Si {@code affectations} est présent/non vide : chaque affectation est
     *       validée (site obligatoire, cohérence horaire), la liste remplace
     *       intégralement l'existante, et {@code siteAffecte} est recalculé en
     *       joignant les noms de sites par {@code " - "} (ordre reçu). Le
     *       {@code siteAffecte} envoyé par le client est ignoré.</li>
     *   <li>Sinon (rétro-compat anciens clients) : on honore le {@code siteAffecte}
     *       reçu tel quel (s'il est fourni) et on en dérive des affectations sans
     *       horaires pour rester cohérent.</li>
     * </ul>
     */
    private void appliquerAffectations(DossierEmploye entity, DossierEmployeDto dto) {
        List<AffectationSite> precedentes = entity.getAffectations() == null ? List.of() : List.copyOf(entity.getAffectations());
        List<AffectationSiteDto> aff = dto.getAffectations();
        if (aff != null && !aff.isEmpty()) {
            aff.forEach(this::validerAffectation);
            entity.setAffectations(mapper.toAffectationEntities(aff));
            entity.setSiteAffecte(deriverSiteAffecte(entity.getAffectations()));
        } else {
            // Rétro-compat : la chaîne du client fait foi et reste conservée telle
            // quelle, séparateurs d'origine compris — on ne la normalise pas.
            if (dto.getSiteAffecte() != null) {
                entity.setSiteAffecte(dto.getSiteAffecte());
            }
            entity.setAffectations(
                    SiteAffecteUtils.affectationsDepuisSiteAffecte(entity.getSiteAffecte()));
        }
        // Une ligne nouvelle arrive sans id ; une ligne déjà persistée renvoie le sien,
        // que MapStruct a recopié. Les affectations dérivées de `siteAffecte` en
        // reçoivent un ici plutôt que dans SiteAffecteUtils, qui doit rester pure.
        AffectationSiteUtils.assurerIds(entity.getAffectations());
        // Lot 1 / 1d (§3.2) : chaque affectation désigne un site du référentiel ; siteAffecte est
        // dérivé de leurs noms officiels, y compris dans la branche rétro-compatible.
        rattacherSites(entity.getAffectations(), precedentes);
        entity.setSiteAffecte(deriverSiteAffecte(entity.getAffectations()));
        // Après la dérivation de `siteAffecte` : la canonicalisation ne touche qu'au rythme,
        // jamais au site, l'ordre entre les deux est donc indifférent — mais elle doit voir
        // TOUTES les affectations, y compris celles dérivées de la branche rétro-compat.
        if (entity.getAffectations() != null) {
            entity.getAffectations().forEach(this::canonicaliserJoursSemaine);
        }
    }

    /**
     * Rattache chaque affectation à un site du référentiel (lot 1 / 1d, D8, conception §3.2) :
     * <ul>
     *   <li>{@code siteId} fourni : le site doit exister (400 sinon) ;</li>
     *   <li>sinon, le libellé est rattaché par code puis nom normalisés
     *       ({@link com.example.Pointage_Cleanic.services.referentiels.ResolutionSites}) ;</li>
     *   <li>libellé inconnu ou ambigu : refusé (400) sur une affectation en cours ; accepté tel
     *       quel, sans {@code siteId}, sur une affectation close (historique d'un site disparu).</li>
     * </ul>
     * Le libellé devient le nom officiel du site. {@code siteLibelleOrigine} (posé par la
     * migration 0030) est conservé d'une écriture à l'autre par l'id de ligne.
     */
    private void rattacherSites(List<AffectationSite> affectations, List<AffectationSite> precedentes) {
        if (affectations == null) {
            return;
        }
        Map<String, String> origines = new HashMap<>();
        precedentes.stream().filter(a -> a != null && a.getId() != null && a.getSiteLibelleOrigine() != null)
                .forEach(a -> origines.put(a.getId(), a.getSiteLibelleOrigine()));
        LocalDate aujourdhui = LocalDate.now(clock);
        for (AffectationSite a : affectations) {
            if (a == null) {
                continue;
            }
            a.setSiteLibelleOrigine(a.getId() == null ? null : origines.get(a.getId()));
            if (a.getSiteId() != null && !a.getSiteId().isBlank()) {
                SiteClient site = resolutionSites.parId(a.getSiteId()).orElseThrow(() ->
                        new IllegalArgumentException("Site inconnu dans le référentiel : " + a.getSiteId()));
                a.setSite(site.getNom());
                continue;
            }
            a.setSiteId(null);
            var r = resolutionSites.resoudre(a.getSite());
            if (r.etat() == com.example.Pointage_Cleanic.services.referentiels.ResolutionSites.Etat.RATTACHE) {
                a.setSiteId(r.site().getId());
                a.setSite(r.site().getNom());
            } else if (a.getDateSortie() == null || !a.getDateSortie().isBefore(aujourdhui)) {
                throw new IllegalArgumentException(messageSiteNonRattache(a.getSite(), r.etat()));
            }
        }
    }

    private static String messageSiteNonRattache(String libelle,
                                                 com.example.Pointage_Cleanic.services.referentiels.ResolutionSites.Etat etat) {
        return etat == com.example.Pointage_Cleanic.services.referentiels.ResolutionSites.Etat.AMBIGU
                ? "Plusieurs sites correspondent à « " + libelle + " » : choisissez le site dans la liste."
                : "Site « " + libelle + " » introuvable dans le référentiel des sites : choisissez-le dans la liste.";
    }

    /**
     * Met la semaine ouvrée d'une affectation sous forme canonique.
     * <p>
     * Liste non vide ⇒ elle fait autorité : on l'écrit normalisée (7 ISO ramené à 0, doublons
     * retirés, tri croissant), on pose le marqueur {@code PERSONNALISE} et on <b>efface</b>
     * {@code jourRepos}. Sans cela une affectation pourrait porter à la fois « LUN_VEN » et
     * « [0, 6] » — deux vérités contradictoires en base, dont seule la seconde compte, et un
     * relecteur de la collection Mongo croirait la première.
     * <p>
     * ⚠ Doublons et 7 ISO sont <b>normalisés, pas refusés</b> : ils sont sans conséquence
     * fonctionnelle (le test du résolveur est un OU) et bloquer l'enregistrement du dossier
     * entier pour cela serait disproportionné. Une valeur hors intervalle, elle, est refusée
     * en amont par {@link #validerAffectation}.
     * <p>
     * ⚠ Liste vide ou nulle ⇒ remise à {@code null} et <b>rien d'autre n'est touché</b> :
     * {@code null} reste ainsi le seul état « pas de jours explicites », et le comportement du
     * parc existant est strictement inchangé.
     */
    private void canonicaliserJoursSemaine(AffectationSite affectation) {
        if (affectation == null) return;
        List<Integer> jours = affectation.getJoursSemaine();
        if (jours == null || jours.isEmpty()) {
            affectation.setJoursSemaine(null);
            return;
        }
        List<Integer> normalises = jours.stream()
                .filter(Objects::nonNull)
                .map(j -> j == 7 ? 0 : j)
                .distinct()
                .sorted()
                .collect(Collectors.toList());
        if (normalises.isEmpty()) {
            affectation.setJoursSemaine(null);
            return;
        }
        affectation.setJoursSemaine(normalises);
        affectation.setJoursTravail(JoursTravail.PERSONNALISE.name());
        affectation.setJourRepos(null);
    }

    /**
     * {@code siteAffecte} ne liste que les sites <b>en cours</b>.
     * <p>
     * ⚠ Les affectations closes étant désormais conservées à vie, y joindre tous les
     * sites ferait grossir ce champ indéfiniment — or il alimente le filtre « Site »
     * de {@link #list} (regex sous-chaîne) : « qui travaille à Yoff ? » finirait par
     * remonter des agents partis depuis des années. Un agent dont tous les sites sont
     * clos a donc un {@code siteAffecte} vide, ce qui est exact : il n'est affecté
     * nulle part. Ses affectations structurées, elles, restent intactes.
     */
    private String deriverSiteAffecte(List<AffectationSite> affectations) {
        return AffectationSiteUtils.actives(affectations, LocalDate.now(clock)).stream()
                .map(AffectationSite::getSite)
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                // Deux créneaux sur un même site (06-10 et 15-19) ne font qu'un site.
                .distinct()
                .collect(Collectors.joining(SiteAffecteUtils.SEPARATEUR));
    }

    /**
     * Refuse une écriture qui ferait disparaître une affectation déjà close : elle
     * constitue l'historique de l'agent, et {@link #appliquerAffectations} remplace la
     * liste <b>en bloc</b>.
     * <p>
     * ⚠ Le rapprochement se fait sur la <b>clé naturelle</b> et non sur l'{@code id} :
     * un client qui ne renverrait pas les ids contournerait autrement la garde, et
     * celle-ci doit valoir dès le premier déploiement, avant tout backfill.
     * <p>
     * ⚠ Le cas « payload sans affectations » est couvert par la même règle : la branche
     * {@code else} d'{@link #appliquerAffectations} écrase alors la liste par celle
     * dérivée de {@code siteAffecte}, ce qui est bien une disparition.
     * <p>
     * Posée sur {@code update} seulement — créer un dossier avec un historique (reprise
     * de données) est légitime.
     */
    private void verifierAffectationsClosesConservees(List<AffectationSite> existantes,
                                                      List<AffectationSiteDto> entrantes) {
        List<AffectationSite> closes =
                AffectationSiteUtils.terminees(existantes, LocalDate.now(clock));
        if (closes.isEmpty()) {
            return;
        }

        // ⚠ Multiset et non Set : deux créneaux clos d'un même site sur la même période
        // (06-10 et 15-19) partagent la même signature — les horaires en sont exclus à
        // dessein. Avec un Set, le retrait de l'un des deux passerait inaperçu.
        Map<String, Long> signaturesEntrantes = (entrantes == null ? List.<AffectationSiteDto>of() : entrantes)
                .stream()
                .filter(a -> a != null)
                .map(a -> AffectationSiteUtils.signature(
                        a.getSite(), a.getDateEntree(), a.getDateSortie()))
                .collect(Collectors.groupingBy(s -> s, HashMap::new, Collectors.counting()));

        for (AffectationSite close : closes) {
            String signature = AffectationSiteUtils.signature(close);
            long restantes = signaturesEntrantes.getOrDefault(signature, 0L);
            signaturesEntrantes.put(signature, restantes - 1);
            if (restantes <= 0) {
                throw new AffectationInvalideException(
                        "L'affectation close sur " + close.getSite()
                                + " (du " + close.getDateEntree() + " au " + close.getDateSortie()
                                + ") ne peut pas être retirée du dossier.");
            }
        }
    }

    private void validerAffectation(AffectationSiteDto affectation) {
        // Lot 1 / 1d : le site se désigne par son siteId (liste du référentiel) ; le libellé seul reste
        // accepté des anciens clients et rattaché par rattacherSites.
        boolean sansSiteId = affectation == null || affectation.getSiteId() == null || affectation.getSiteId().isBlank();
        if (affectation == null || (sansSiteId && (affectation.getSite() == null || affectation.getSite().isBlank()))) {
            throw new IllegalArgumentException("Le site de l'affectation est obligatoire");
        }
        String debut = affectation.getHoraireDebut();
        String fin = affectation.getHoraireFin();
        boolean debutPresent = debut != null && !debut.isBlank();
        boolean finPresent = fin != null && !fin.isBlank();
        // Contrainte de cohérence uniquement si les DEUX horaires sont présents.
        if (debutPresent && finPresent) {
            LocalTime tDebut = parseHeure(debut, affectation.getSite());
            LocalTime tFin = parseHeure(fin, affectation.getSite());
            if (!tDebut.isBefore(tFin)) {
                throw new IllegalArgumentException(
                        "horaireDebut doit être antérieur à horaireFin pour le site "
                                + affectation.getSite());
            }
        }

        // Semaine ouvrée du site : même oracle que le champ homonyme de l'employé, mais
        // PERSONNALISE y est légitime — c'est justement le niveau auquel il désigne
        // quelque chose (la liste joursSemaine ci-dessous).
        String joursTravail = affectation.getJoursTravail();
        if (joursTravail != null && !joursTravail.isBlank()
                && !estJoursTravailValide(joursTravail)) {
            throw new IllegalArgumentException(
                    "joursTravail invalide pour le site " + affectation.getSite()
                            + " : " + joursTravail
                            + " (valeurs autorisées : LUN_VEN, LUN_SAM, LUN_DIM, PERSONNALISE)");
        }

        // Jours travaillés explicites : 0 = dimanche … 6 = samedi (7 toléré pour dimanche,
        // comme jourRepos). Une valeur hors intervalle serait silencieusement ignorée par le
        // résolveur — donc indétectable, exactement le piège déjà traité pour jourRepos.
        List<Integer> joursSemaine = affectation.getJoursSemaine();
        if (joursSemaine != null) {
            for (Integer j : joursSemaine) {
                if (j == null || j < 0 || j > 7) {
                    throw new IllegalArgumentException(
                            "joursSemaine invalide pour le site " + affectation.getSite()
                                    + " : " + j
                                    + " (0 = dimanche … 6 = samedi)");
                }
            }
        }

        // PERSONNALISE sans aucun jour : le marqueur promet une liste qui n'existe pas, et le
        // résolveur ne peut alors QUE tomber en échelon permissif (site réputé travaillé tous
        // les jours) — soit l'inverse de ce que la RH croit avoir saisi. Refusé à l'ÉCRITURE ;
        // la lecture, elle, reste permissive pour une donnée déjà présente en base.
        if (estMarqueurPersonnalise(joursTravail)
                && (joursSemaine == null || joursSemaine.isEmpty())) {
            throw new IllegalArgumentException(
                    "Au moins un jour travaillé est requis pour le site "
                            + affectation.getSite() + " lorsque joursTravail = PERSONNALISE");
        }

        // Jour de repos hebdomadaire : facultatif (null ⇒ repos dominical implicite), mais
        // une valeur hors intervalle serait silencieusement sans effet dans le résolveur —
        // et donc indétectable. 0 = dimanche … 6 = samedi, 7 toléré pour dimanche (ISO).
        Integer jourRepos = affectation.getJourRepos();
        if (jourRepos != null && (jourRepos < 0 || jourRepos > 7)) {
            throw new IllegalArgumentException(
                    "jourRepos invalide pour le site " + affectation.getSite()
                            + " : " + jourRepos
                            + " (0 = dimanche … 6 = samedi)");
        }

        // Période de présence sur le site. Les deux bornes restent FACULTATIVES :
        // l'import bulk et SiteAffecteUtils.affectationsDepuisSiteAffecte produisent
        // des affectations sans aucune date, les exiger casserait ces deux flux.
        LocalDate dateEntree = affectation.getDateEntree();
        LocalDate dateSortie = affectation.getDateSortie();
        if (dateEntree != null && dateSortie != null && dateSortie.isBefore(dateEntree)) {
            throw new IllegalArgumentException(
                    "dateSortie doit être postérieure ou égale à dateEntree pour le site "
                            + affectation.getSite());
        }
    }

    private LocalTime parseHeure(String valeur, String site) {
        try {
            return LocalTime.parse(valeur);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    "Horaire invalide (format attendu HH:mm) pour le site " + site + " : " + valeur);
        }
    }

    // =========================================================================
    //  Import bulk — POST /api/dossier-employe/bulk
    // =========================================================================

    /**
     * Import massif de dossiers employés en un seul appel.
     * <p>
     * Deux stratégies possibles :
     * <ul>
     *   <li>{@link StrategieErreursImport#TOUT_OU_RIEN} : toute erreur de validation
     *       annule l'import (aucune insertion, rapport d'erreurs complet).</li>
     *   <li>{@link StrategieErreursImport#IMPORTER_LIGNES_VALIDES} : insère les
     *       lignes valides, rapporte les autres.</li>
     * </ul>
     * <p>
     * <b>Atomicité :</b> MongoDB en déploiement standalone (sans replica set) ne
     * supporte pas les transactions multi-documents. L'atomicité
     * {@code TOUT_OU_RIEN} est garantie par validation préalable du batch entier
     * avant tout {@code saveAll()}. Si {@code saveAll()} échoue à mi-parcours
     * (race condition sur l'index unique {@code matricule}, erreur I/O Mongo),
     * une {@link BulkInsertPartialFailureException} est levée avec la liste
     * des IDs déjà persistés — aucun rollback compensatoire n'est tenté.
     * <p>
     * Validation plus stricte que le CRUD unitaire sur un point : l'association
     * {@code situationMatrimoniale == MARIE} ⇒ {@code nombreEnfants} non null
     * est enforcée ici (alors que {@link #create} se contente de nullifier
     * {@code nombreEnfants} hors MARIE).
     * <p>
     * <b>Affectations :</b> l'import bulk ne gère PAS les tranches horaires
     * (comme la photo). Les {@code affectations} sont dérivées du
     * {@code siteAffecte} importé (sites sans horaires) via
     * {@link SiteAffecteUtils#affectationsDepuisSiteAffecte}, pour rester
     * cohérent avec le CRUD unitaire.
     *
     * @param request   requête contenant les lignes et la stratégie d'erreurs
     * @param userEmail email de l'utilisateur ayant déclenché l'import (audit log)
     * @return rapport détaillé (total / inserted / failed / insertedIds / errors)
     */
    public DossierEmployeBulkImportResponse importBulk(
            DossierEmployeBulkImportRequest request, String userEmail) {

        long t0 = System.currentTimeMillis();

        validerGardeFousRequete(request);

        List<DossierEmployeBulkLigneDto> lignes = request.employes();
        int total = lignes.size();
        Map<Integer, List<DossierEmployeImportError>> errorsByLine = new LinkedHashMap<>();
        for (int i = 0; i < total; i++) {
            errorsByLine.put(i, new ArrayList<>());
        }

        // Passe 1 : validations unitaires (champs obligatoires, cohérences, valeurs).
        for (int i = 0; i < total; i++) {
            validerLigne(i, lignes.get(i), errorsByLine);
        }

        // Passe 2 : unicité matricule + agentId DANS le payload.
        detecterDoublonsMatriculePayload(lignes, errorsByLine);
        detecterDoublonsAgentIdPayload(lignes, errorsByLine);

        // Passe 3 : unicité matricule + agentId EN BASE (une requête Mongo chacun).
        detecterDoublonsMatriculeBase(lignes, errorsByLine);
        detecterDoublonsAgentIdBase(lignes, errorsByLine);

        // Passe 4 : résolution des supérieurs hiérarchiques + détection cycles.
        Map<String, DossierEmploye> superieursBaseParMatricule =
                resoudreSuperieursEnBase(lignes, errorsByLine);
        Map<Integer, String> supInternesAResoudre = new HashMap<>();
        detecterCyclesSuperieurs(lignes, errorsByLine, superieursBaseParMatricule, supInternesAResoudre);

        // Passe 5 (lot 1 / 1d, §3.2) : chaque site importé doit désigner un site du référentiel.
        detecterSitesNonRattaches(lignes, errorsByLine);
        detecterTelephones(lignes, errorsByLine);

        // Sélection des lignes valides (sans erreur).
        List<Integer> indicesValides = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            if (errorsByLine.get(i).isEmpty()) {
                indicesValides.add(i);
            }
        }

        List<DossierEmployeImportError> allErrors = errorsByLine.values().stream()
                .flatMap(List::stream).collect(Collectors.toList());

        // Branchement stratégie.
        if (!allErrors.isEmpty() && request.strategieErreurs() == StrategieErreursImport.TOUT_OU_RIEN) {
            long durationMs = System.currentTimeMillis() - t0;
            log.info("Import bulk RH annulé (TOUT_OU_RIEN) : total={}, failed={}, durée={}ms, user={}",
                    total, allErrors.size(), durationMs, userEmail);
            return new DossierEmployeBulkImportResponse(
                    total, 0, allErrors.size(), Collections.emptyList(), allErrors);
        }

        if (indicesValides.isEmpty()) {
            long durationMs = System.currentTimeMillis() - t0;
            log.info("Import bulk RH : aucune ligne valide à insérer, total={}, failed={}, durée={}ms, user={}",
                    total, allErrors.size(), durationMs, userEmail);
            return new DossierEmployeBulkImportResponse(
                    total, 0, allErrors.size(), Collections.emptyList(), allErrors);
        }

        // Préparation des entités à insérer.
        List<DossierEmploye> aInserer = new ArrayList<>(indicesValides.size());
        for (int i : indicesValides) {
            DossierEmployeBulkLigneDto dto = lignes.get(i);
            DossierEmploye entity = mapper.toEntity(dto);
            horodaterCode(entity);
            // Résolution du supérieur en base (connu à cette étape).
            if (dto.getSuperieurHierarchiqueMatricule() != null
                    && superieursBaseParMatricule.containsKey(dto.getSuperieurHierarchiqueMatricule())) {
                DossierEmploye sup = superieursBaseParMatricule.get(dto.getSuperieurHierarchiqueMatricule());
                // 1d-2 : seul l'id est enregistré ; le nom se lit dans la fiche du supérieur.
                entity.setSuperieurHierarchiqueId(sup.getId());
            }
            nettoyerChampsOptionnels(entity);
            entity.setTelephone(com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation
                    .telephone(entity.getTelephone()).valeur());
            // Import bulk : pas de gestion des horaires (comme la photo). Les
            // affectations sont dérivées du siteAffecte importé (sites sans
            // horaires) pour rester cohérent avec le CRUD unitaire.
            entity.setAffectations(
                    SiteAffecteUtils.affectationsDepuisSiteAffecte(entity.getSiteAffecte()));
            // Troisième point de création d'affectations (avec appliquerAffectations et
            // le backfill) : leur poser un id ici évite d'attendre le prochain démarrage.
            AffectationSiteUtils.assurerIds(entity.getAffectations());
            rattacherSites(entity.getAffectations(), List.of());
            entity.setSiteAffecte(deriverSiteAffecte(entity.getAffectations()));
            aInserer.add(entity);
        }

        // Insertion batch.
        List<String> insertedIds;
        try {
            List<DossierEmploye> saved = dossierEmployeRepository.saveAll(aInserer);
            insertedIds = saved.stream().map(DossierEmploye::getId).toList();

            // Pass B : résoudre les supérieurs INTERNES au payload (maintenant que les IDs existent).
            Map<String, DossierEmploye> savedParMatricule = saved.stream()
                    .collect(Collectors.toMap(DossierEmploye::getMatricule, d -> d));
            for (Map.Entry<Integer, String> entry : supInternesAResoudre.entrySet()) {
                int indexLigne = entry.getKey();
                String matriculeSup = entry.getValue();
                DossierEmploye ligneSauvee = savedParMatricule.get(lignes.get(indexLigne).getMatricule());
                DossierEmploye superieurSauve = savedParMatricule.get(matriculeSup);
                if (ligneSauvee == null || superieurSauve == null) continue;
                mongoTemplate.updateFirst(
                        Query.query(Criteria.where("_id").is(ligneSauvee.getId())),
                        new Update()
                                .set("superieurHierarchiqueId", superieurSauve.getId()),
                        DossierEmploye.class);
            }
        } catch (RuntimeException ex) {
            // Tentative de récupération des IDs déjà persistés (race / échec partiel).
            List<String> idsDejaInseres;
            try {
                idsDejaInseres = dossierEmployeRepository.findByMatriculeIn(
                                aInserer.stream().map(DossierEmploye::getMatricule).toList())
                        .stream().map(DossierEmploye::getId).toList();
            } catch (RuntimeException lookupEx) {
                idsDejaInseres = Collections.emptyList();
            }
            log.error("Import bulk RH : échec saveAll à mi-parcours, user={}, idsDejaInseres={}",
                    userEmail, idsDejaInseres, ex);
            throw new BulkInsertPartialFailureException(
                    "Échec de l'insertion bulk à mi-parcours : " + ex.getMessage(),
                    idsDejaInseres, ex);
        }

        long durationMs = System.currentTimeMillis() - t0;
        log.info("Import bulk RH terminé : total={}, inserted={}, failed={}, durée={}ms, user={}",
                total, insertedIds.size(), allErrors.size(), durationMs, userEmail);
        if (log.isDebugEnabled() && !allErrors.isEmpty()) {
            allErrors.forEach(e -> log.debug("  erreur: index={} matricule={} field={} code={} msg={}",
                    e.index(), e.matricule(), e.field(), e.code(), e.message()));
        }

        return new DossierEmployeBulkImportResponse(
                total, insertedIds.size(), allErrors.size(), insertedIds, allErrors);
    }

    private void validerGardeFousRequete(DossierEmployeBulkImportRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("La requête d'import est obligatoire");
        }
        if (request.employes() == null || request.employes().isEmpty()) {
            throw new IllegalArgumentException("Le batch d'import ne peut pas être vide");
        }
        long bulkMaxSize = parametres.entierA(DefinitionsParametres.Rh.IMPORT_BULK_MAX, LocalDate.now(clock));
        if (request.employes().size() > bulkMaxSize) {
            throw new IllegalArgumentException(
                    "Taille du batch supérieure à la limite autorisée : "
                            + request.employes().size() + " > " + bulkMaxSize);
        }
    }

    /** Lot 1 / 1d : téléphone reconnu, et unique dans le fichier comme en base. */
    private void detecterTelephones(List<DossierEmployeBulkLigneDto> lignes,
                                    Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        Map<String, Integer> vus = new HashMap<>();
        for (int i = 0; i < lignes.size(); i++) {
            DossierEmployeBulkLigneDto dto = lignes.get(i);
            if (dto == null) {
                continue;
            }
            var t = com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation.telephone(dto.getTelephone());
            if (t.etat() == com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation.EtatTelephone.NON_NORMALISABLE) {
                errorsByLine.get(i).add(new DossierEmployeImportError(i, dto.getMatricule(), "telephone",
                        "TELEPHONE_INVALIDE", MESSAGE_TELEPHONE_INVALIDE));
            } else if (t.valeur() != null) {
                boolean doublon = vus.putIfAbsent(t.valeur(), i) != null
                        || mongoTemplate.exists(Query.query(Criteria.where("telephone").is(t.valeur())), DossierEmploye.class);
                if (doublon) {
                    errorsByLine.get(i).add(new DossierEmployeImportError(i, dto.getMatricule(), "telephone",
                            "TELEPHONE_DEJA_UTILISE", "Ce numéro de téléphone est déjà celui d'une autre fiche."));
                }
            }
        }
    }

    private void detecterSitesNonRattaches(List<DossierEmployeBulkLigneDto> lignes,
                                           Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        for (int i = 0; i < lignes.size(); i++) {
            DossierEmployeBulkLigneDto dto = lignes.get(i);
            if (dto == null) {
                continue;
            }
            for (String libelle : SiteAffecteUtils.decouper(dto.getSiteAffecte())) {
                var r = resolutionSites.resoudre(libelle);
                if (r.etat() != com.example.Pointage_Cleanic.services.referentiels.ResolutionSites.Etat.RATTACHE) {
                    errorsByLine.get(i).add(new DossierEmployeImportError(i, dto.getMatricule(), "siteAffecte",
                            r.etat() == com.example.Pointage_Cleanic.services.referentiels.ResolutionSites.Etat.AMBIGU
                                    ? "SITE_AMBIGU" : "SITE_INCONNU",
                            messageSiteNonRattache(libelle, r.etat())));
                }
            }
        }
    }

    private void validerLigne(int index, DossierEmployeBulkLigneDto dto,
                               Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        if (dto == null) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, null, null, "CHAMP_OBLIGATOIRE", "La ligne est vide"));
            return;
        }
        exigerNonBlank(errorsByLine, index, dto, "matricule", dto.getMatricule());
        if (dto.getAgentId() == null || dto.getAgentId().isBlank()) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "agentId", "AGENT_ID_OBLIGATOIRE",
                    "L'agentId est obligatoire"));
        } else if (!AGENT_ID_PATTERN.matcher(dto.getAgentId()).matches()) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "agentId", "AGENT_ID_FORMAT_INVALIDE",
                    "L'agentId doit être composé d'exactement 4 chiffres"));
        }
        exigerNonBlank(errorsByLine, index, dto, "nom", dto.getNom());
        exigerNonBlank(errorsByLine, index, dto, "prenom", dto.getPrenom());
        exigerNonBlank(errorsByLine, index, dto, "poste", dto.getPoste());
        if (dto.getDateEmbauche() == null) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "dateEmbauche", "CHAMP_OBLIGATOIRE",
                    "La date d'embauche est obligatoire"));
        }
        if (dto.getStatut() == null) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "statut", "CHAMP_OBLIGATOIRE",
                    "Le statut est obligatoire"));
        }
        if (dto.getGenre() == null) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "genre", "CHAMP_OBLIGATOIRE",
                    "Le genre est obligatoire"));
        }

        if (dto.getNombreEnfants() != null && dto.getNombreEnfants() < 0) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "nombreEnfants", "VALEUR_INVALIDE",
                    "nombreEnfants doit être >= 0"));
        }

        if (dto.getStatut() == StatutDossierEmploye.EN_PERIODE_ESSAI
                && dto.getDureeEssaiMois() == null) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "dureeEssaiMois", "VALIDATION_CONDITIONNELLE",
                    "dureeEssaiMois est obligatoire lorsque statut = EN_PERIODE_ESSAI"));
        }
        if (dto.getDureeEssaiMois() != null && dto.getDureeEssaiMois() < 1) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "dureeEssaiMois", "VALEUR_INVALIDE",
                    "dureeEssaiMois doit être >= 1"));
        }

        if (dto.getSituationMatrimoniale() == SituationMatrimoniale.MARIE
                && dto.getNombreEnfants() == null) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "nombreEnfants", "VALIDATION_CONDITIONNELLE",
                    "nombreEnfants est obligatoire lorsque situationMatrimoniale = MARIE"));
        }

        // joursTravail : optionnel (le front ne l'importe pas). Validé seulement
        // s'il est présent, pour ne pas casser le template existant.
        //
        // ⚠ PERSONNALISE est refusé ici comme au niveau du dossier : l'import ne construit
        // que des affectations dérivées de `siteAffecte`, donc dépourvues de `joursSemaine`.
        // L'accepter poserait un marqueur ne désignant aucune liste, et le message annoncé à
        // l'utilisateur ne propose de toute façon que les trois préréglages.
        String joursTravail = dto.getJoursTravail();
        boolean joursTravailInvalide = joursTravail != null && !joursTravail.isBlank()
                && (!estJoursTravailValide(joursTravail) || estMarqueurPersonnalise(joursTravail));
        if (joursTravailInvalide) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), "joursTravail", "VALEUR_INVALIDE",
                    "joursTravail invalide (valeurs autorisées : LUN_VEN, LUN_SAM, LUN_DIM)"));
        }
    }

    private void exigerNonBlank(Map<Integer, List<DossierEmployeImportError>> errorsByLine,
                                 int index, DossierEmployeBulkLigneDto dto,
                                 String field, String value) {
        if (value == null || value.isBlank()) {
            errorsByLine.get(index).add(new DossierEmployeImportError(
                    index, dto.getMatricule(), field, "CHAMP_OBLIGATOIRE",
                    "Le champ " + field + " est obligatoire"));
        }
    }

    private void detecterDoublonsMatriculePayload(List<DossierEmployeBulkLigneDto> lignes,
                                                    Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        Map<String, List<Integer>> indicesParMatricule = new HashMap<>();
        for (int i = 0; i < lignes.size(); i++) {
            String m = lignes.get(i).getMatricule();
            if (m == null || m.isBlank()) continue;
            indicesParMatricule.computeIfAbsent(m, k -> new ArrayList<>()).add(i);
        }
        indicesParMatricule.forEach((matricule, indices) -> {
            if (indices.size() < 2) return;
            for (int idx : indices) {
                errorsByLine.get(idx).add(new DossierEmployeImportError(
                        idx, matricule, "matricule", "MATRICULE_DUPLIQUE_PAYLOAD",
                        "Le matricule " + matricule + " apparaît plusieurs fois dans le batch"));
            }
        });
    }

    private void detecterDoublonsAgentIdPayload(List<DossierEmployeBulkLigneDto> lignes,
                                                  Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        Map<String, List<Integer>> indicesParAgentId = new HashMap<>();
        for (int i = 0; i < lignes.size(); i++) {
            String a = lignes.get(i).getAgentId();
            if (a == null || a.isBlank()) continue;
            indicesParAgentId.computeIfAbsent(a, k -> new ArrayList<>()).add(i);
        }
        indicesParAgentId.forEach((agentId, indices) -> {
            if (indices.size() < 2) return;
            for (int idx : indices) {
                errorsByLine.get(idx).add(new DossierEmployeImportError(
                        idx, lignes.get(idx).getMatricule(), "agentId", "AGENT_ID_DUPLIQUE_PAYLOAD",
                        "L'agentId " + agentId + " apparaît plusieurs fois dans le batch"));
            }
        });
    }

    private void detecterDoublonsAgentIdBase(List<DossierEmployeBulkLigneDto> lignes,
                                               Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        Set<String> agentIdsNonVides = lignes.stream()
                .map(DossierEmployeBulkLigneDto::getAgentId)
                .filter(a -> a != null && !a.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (agentIdsNonVides.isEmpty()) return;

        Set<String> agentIdsEnBase = dossierEmployeRepository
                .findByAgentIdIn(agentIdsNonVides)
                .stream()
                .map(DossierEmploye::getAgentId)
                .collect(Collectors.toSet());

        for (int i = 0; i < lignes.size(); i++) {
            String a = lignes.get(i).getAgentId();
            if (a != null && agentIdsEnBase.contains(a)) {
                errorsByLine.get(i).add(new DossierEmployeImportError(
                        i, lignes.get(i).getMatricule(), "agentId", "AGENT_ID_DUPLIQUE_BASE",
                        "Un dossier existe déjà en base avec l'agentId " + a));
            }
        }
    }

    private void detecterDoublonsMatriculeBase(List<DossierEmployeBulkLigneDto> lignes,
                                                 Map<Integer, List<DossierEmployeImportError>> errorsByLine) {
        Set<String> matriculesNonVides = lignes.stream()
                .map(DossierEmployeBulkLigneDto::getMatricule)
                .filter(m -> m != null && !m.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (matriculesNonVides.isEmpty()) return;

        Set<String> matriculesEnBase = dossierEmployeRepository
                .findByMatriculeIn(matriculesNonVides)
                .stream()
                .map(DossierEmploye::getMatricule)
                .collect(Collectors.toSet());

        for (int i = 0; i < lignes.size(); i++) {
            String m = lignes.get(i).getMatricule();
            if (m != null && matriculesEnBase.contains(m)) {
                errorsByLine.get(i).add(new DossierEmployeImportError(
                        i, m, "matricule", "MATRICULE_DUPLIQUE_BASE",
                        "Un dossier existe déjà en base avec le matricule " + m));
            }
        }
    }

    /**
     * Résout les supérieurs référencés par matricule qui ne sont PAS dans le payload :
     * ils doivent exister en base. Retourne le mapping matricule → DossierEmploye (base).
     * Ajoute une erreur SUPERIEUR_INEXISTANT si un matricule de supérieur n'est trouvé
     * ni dans le payload ni en base.
     */
    private Map<String, DossierEmploye> resoudreSuperieursEnBase(
            List<DossierEmployeBulkLigneDto> lignes,
            Map<Integer, List<DossierEmployeImportError>> errorsByLine) {

        Set<String> matriculesPayload = lignes.stream()
                .map(DossierEmployeBulkLigneDto::getMatricule)
                .filter(m -> m != null && !m.isBlank())
                .collect(Collectors.toSet());

        // Ensemble des matricules de supérieurs qui ne sont pas satisfaits par le payload.
        Set<String> matriculesSupAResoudre = lignes.stream()
                .map(DossierEmployeBulkLigneDto::getSuperieurHierarchiqueMatricule)
                .filter(m -> m != null && !m.isBlank())
                .filter(m -> !matriculesPayload.contains(m))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<String, DossierEmploye> parMatricule = new HashMap<>();
        if (!matriculesSupAResoudre.isEmpty()) {
            dossierEmployeRepository.findByMatriculeIn(matriculesSupAResoudre)
                    .forEach(d -> parMatricule.put(d.getMatricule(), d));
        }

        for (int i = 0; i < lignes.size(); i++) {
            String supMat = lignes.get(i).getSuperieurHierarchiqueMatricule();
            if (supMat == null || supMat.isBlank()) continue;
            boolean danlePayload = matriculesPayload.contains(supMat);
            boolean enBase = parMatricule.containsKey(supMat);
            if (!danlePayload && !enBase) {
                errorsByLine.get(i).add(new DossierEmployeImportError(
                        i, lignes.get(i).getMatricule(), "superieurHierarchiqueMatricule",
                        "SUPERIEUR_INEXISTANT",
                        "Le supérieur avec matricule " + supMat + " n'existe ni dans le batch ni en base"));
            }
        }
        return parMatricule;
    }

    /**
     * DFS 3-couleurs sur le graphe {ligne → ligne supérieure} pour les arêtes
     * strictement internes au payload. Toute ligne appartenant à un cycle
     * reçoit une erreur {@code REFERENCE_CIRCULAIRE}.
     * Alimente également {@code supInternesAResoudre} avec les arêtes non cycliques
     * qui devront être traitées en Pass B post-insert.
     */
    private void detecterCyclesSuperieurs(
            List<DossierEmployeBulkLigneDto> lignes,
            Map<Integer, List<DossierEmployeImportError>> errorsByLine,
            Map<String, DossierEmploye> superieursBaseParMatricule,
            Map<Integer, String> supInternesAResoudre) {

        Map<String, Integer> indexParMatricule = new HashMap<>();
        for (int i = 0; i < lignes.size(); i++) {
            String m = lignes.get(i).getMatricule();
            if (m != null && !m.isBlank() && !indexParMatricule.containsKey(m)) {
                // En cas de doublon payload, on ne garde que la première occurrence
                // pour le graphe — les doublons sont déjà signalés par ailleurs.
                indexParMatricule.put(m, i);
            }
        }

        // Construction du graphe (arêtes intra-payload uniquement).
        Map<Integer, Integer> parent = new HashMap<>();
        for (int i = 0; i < lignes.size(); i++) {
            String supMat = lignes.get(i).getSuperieurHierarchiqueMatricule();
            if (supMat == null || supMat.isBlank()) continue;
            if (superieursBaseParMatricule.containsKey(supMat)) continue; // arête externe, skip
            Integer idxSup = indexParMatricule.get(supMat);
            if (idxSup == null) continue; // SUPERIEUR_INEXISTANT déjà signalé
            if (idxSup == i) {
                // auto-référence = cycle trivial
                errorsByLine.get(i).add(new DossierEmployeImportError(
                        i, lignes.get(i).getMatricule(), "superieurHierarchiqueMatricule",
                        "REFERENCE_CIRCULAIRE",
                        "Référence circulaire : la ligne se désigne elle-même comme supérieur"));
                continue;
            }
            parent.put(i, idxSup);
            supInternesAResoudre.put(i, supMat);
        }

        // DFS 3-couleurs : 0=blanc, 1=gris (en cours), 2=noir (fini).
        int n = lignes.size();
        int[] color = new int[n];
        Set<Integer> enCycle = new HashSet<>();
        for (int start = 0; start < n; start++) {
            if (color[start] != 0) continue;
            // Parcours itératif le long de la chaîne parent.
            List<Integer> pile = new ArrayList<>();
            int cur = start;
            while (cur != -1 && color[cur] == 0) {
                color[cur] = 1;
                pile.add(cur);
                Integer next = parent.get(cur);
                cur = (next == null) ? -1 : next;
            }
            if (cur != -1 && color[cur] == 1) {
                // cycle détecté : cur est le point d'entrée, tous les éléments
                // de pile à partir de cur sont dans le cycle.
                int idxCur = pile.indexOf(cur);
                for (int k = idxCur; k < pile.size(); k++) {
                    enCycle.add(pile.get(k));
                }
            }
            for (int p : pile) color[p] = 2;
        }

        for (int idx : enCycle) {
            // Nettoyer l'arête "interne à résoudre" pour cette ligne : elle n'est pas insérable.
            supInternesAResoudre.remove(idx);
            errorsByLine.get(idx).add(new DossierEmployeImportError(
                    idx, lignes.get(idx).getMatricule(), "superieurHierarchiqueMatricule",
                    "REFERENCE_CIRCULAIRE",
                    "Référence circulaire détectée entre plusieurs lignes du batch"));
        }
    }
}