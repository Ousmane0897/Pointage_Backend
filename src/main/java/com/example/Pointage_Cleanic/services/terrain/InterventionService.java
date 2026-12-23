package com.example.Pointage_Cleanic.services.terrain;

import com.example.Pointage_Cleanic.Enum.fichiers.CategorieFichier;
import com.example.Pointage_Cleanic.Enum.fichiers.TypeProprietaireFichier;
import com.example.Pointage_Cleanic.entities.fichiers.Fichier;
import com.example.Pointage_Cleanic.entities.terrain.SignatureClient;
import com.example.Pointage_Cleanic.services.fichiers.FichierService;
import com.example.Pointage_Cleanic.services.fichiers.StockageFichiersGridFs;
import com.example.Pointage_Cleanic.Dto.terrain.FicheInterventionDto;
import com.example.Pointage_Cleanic.Dto.terrain.PhotoMetaDto;
import com.example.Pointage_Cleanic.Enum.terrain.MomentPhoto;
import com.example.Pointage_Cleanic.Enum.terrain.StatutIntervention;
import com.example.Pointage_Cleanic.Mapper.terrain.FicheInterventionMapper;
import com.example.Pointage_Cleanic.entities.rh.DossierEmploye;
import com.example.Pointage_Cleanic.entities.terrain.FicheIntervention;
import com.example.Pointage_Cleanic.entities.terrain.PhotoInterventionFichier;
import com.example.Pointage_Cleanic.entities.terrain.SiteClient;
import com.example.Pointage_Cleanic.exception.ResourceNotFoundException;
import com.example.Pointage_Cleanic.repositories.terrain.FicheInterventionRepository;
import com.example.Pointage_Cleanic.util.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class InterventionService {

    private final FicheInterventionRepository repository;
    private final FicheInterventionMapper mapper;
    private final MongoTemplate mongoTemplate;
    private final ReferentielRhService referentielRh;
    private final SiteClientService siteService;
    private final CompteurTerrainService compteur;
    private final InterventionPdfService pdfService;
    private final FichierService fichiers;
    private final com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel executeur;

    public PageResponse<FicheInterventionDto> list(int page, int size, LocalDate dateDebut, LocalDate dateFin,
                                                   String siteId, String employeId, StatutIntervention statut) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("dateDebut").descending());
        Query query = new Query().with(pageable);
        if (dateDebut != null) query.addCriteria(Criteria.where("dateDebut").gte(dateDebut.atStartOfDay()));
        if (dateFin != null) query.addCriteria(Criteria.where("dateDebut").lte(dateFin.atTime(LocalTime.MAX)));
        if (siteId != null && !siteId.isBlank()) query.addCriteria(Criteria.where("siteId").is(siteId));
        if (employeId != null && !employeId.isBlank()) query.addCriteria(Criteria.where("employeId").is(employeId));
        if (statut != null) query.addCriteria(Criteria.where("statut").is(statut));

        List<FicheIntervention> results = mongoTemplate.find(query, FicheIntervention.class);
        long total = mongoTemplate.count(Query.of(query).limit(-1).skip(-1), FicheIntervention.class);
        return new PageResponse<>(results.stream().map(this::versDto).toList(), total);
    }

    public FicheInterventionDto getById(String id) {
        return versDto(loadOrThrow(id));
    }

    public FicheInterventionDto create(FicheInterventionDto dto, MultipartFile[] photos) throws IOException {
        FicheIntervention entity = mapper.toEntity(dto);
        entity.setId(null);
        denormaliser(entity);

        entity.setNumero(compteur.genererNumeroIntervention(LocalDate.now()));
        if (entity.getStatut() == null) {
            entity.setStatut(StatutIntervention.BROUILLON);
        }
        entity.setDuree(calculerDuree(entity.getDateDebut(), entity.getDateFin()));

        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setId(new org.bson.types.ObjectId().toHexString());
        entity.setPhotos(new ArrayList<>());
        return versDto(enregistrer(entity, preparerPhotos(photos, dto.getPhotosMeta()), List.of(),
                preparerSignature(entity.getSignatureClient(), null), null, null));
    }

    public FicheInterventionDto update(String id, FicheInterventionDto dto, MultipartFile[] photos) throws IOException {
        FicheIntervention entity = loadOrThrow(id);

        List<PhotoInterventionFichier> existantes = entity.getPhotos() == null
                ? new ArrayList<>() : entity.getPhotos();
        String signatureAvant = entity.getSignatureClient() == null ? null : entity.getSignatureClient().getFichierId();
        String dataUrlAvant = entity.getSignatureClient() == null ? null : entity.getSignatureClient().getDataUrl();

        mapper.updateEntityFromDto(dto, entity);
        denormaliser(entity);

        // Photos conservées (indices) + nouvelles photos uploadées
        List<PhotoInterventionFichier> finales = new ArrayList<>();
        List<Integer> conservees = dto.getPhotosConservees();
        if (conservees == null) {
            finales.addAll(existantes); // aucune indication → on conserve tout l'existant
        } else {
            for (Integer idx : conservees) {
                if (idx != null && idx >= 0 && idx < existantes.size()) {
                    finales.add(existantes.get(idx));
                }
            }
        }
        entity.setPhotos(finales);
        // 1i : une photo non conservée passe en RETIRE (avant 1i, elle était effacée du document).
        List<String> retirees = existantes.stream().filter(p -> !finales.contains(p))
                .map(PhotoInterventionFichier::getFichierId).filter(java.util.Objects::nonNull).toList();

        entity.setDuree(calculerDuree(entity.getDateDebut(), entity.getDateFin()));
        entity.setUpdatedAt(LocalDateTime.now());
        return versDto(enregistrer(entity, preparerPhotos(photos, dto.getPhotosMeta()), retirees,
                preparerSignature(entity.getSignatureClient(), signatureAvant), signatureAvant, dataUrlAvant));
    }

    public void delete(String id) {
        repository.delete(loadOrThrow(id));
    }

    /** Photo d'une intervention (lot 1 / 1i : GridFS, ou octets d'avant la reprise 0055) ; vide sans contenu. */
    public java.util.Optional<FichierService.Contenu> contenuPhoto(PhotoInterventionFichier photo) {
        return fichiers.place(photo.getFichierId(), photo.getContenu(), TypeProprietaireFichier.INTERVENTION,
                CategorieFichier.PHOTO);
    }

    public PhotoInterventionFichier getPhoto(String id, int index) {
        FicheIntervention fiche = loadOrThrow(id);
        if (fiche.getPhotos() == null || index < 0 || index >= fiche.getPhotos().size()) {
            throw new ResourceNotFoundException("Photo introuvable : intervention " + id + " index " + index);
        }
        return fiche.getPhotos().get(index);
    }

    public byte[] genererPdf(String id) {
        return pdfService.generer(loadOrThrow(id));
    }

    public FicheIntervention loadOrThrow(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Intervention introuvable : " + id));
    }

    // ───────────────────────── Helpers ─────────────────────────

    private void denormaliser(FicheIntervention entity) {
        DossierEmploye employe = referentielRh.valideEtCharge(entity.getEmployeId());
        entity.setEmployeMatricule(employe.getMatricule());
        entity.setEmployeNom(ReferentielRhService.nomComplet(employe));

        SiteClient site = siteService.loadOrThrow(entity.getSiteId());
        entity.setSiteCode(site.getCode());
        entity.setSiteNom(site.getNom());
    }

    /** Photo reçue, déposée dans GridFS hors transaction, avec son moment et sa légende. */
    private record PhotoPreparee(FichierService.ContenuPrepare contenu, MomentPhoto moment, String legende) {
    }

    private List<PhotoPreparee> preparerPhotos(MultipartFile[] photos, List<PhotoMetaDto> photosMeta) {
        List<PhotoPreparee> result = new ArrayList<>();
        if (photos == null) {
            return result;
        }
        for (int i = 0; i < photos.length; i++) {
            FichierService.ContenuPrepare c = fichiers.preparerSiPresent(photos[i], CategorieFichier.PHOTO);
            if (c == null) continue;
            PhotoMetaDto meta = (photosMeta != null && i < photosMeta.size()) ? photosMeta.get(i) : null;
            result.add(new PhotoPreparee(c,
                    meta != null && meta.getMoment() != null ? meta.getMoment() : MomentPhoto.AUTRE,
                    meta != null ? meta.getLegende() : null));
        }
        return result;
    }

    /**
     * Signature du client (lot 1 / 1i) : l'écran envoie une data URL ; elle va dans GridFS et la fiche
     * ne garde que {@code fichierId}. La même signature renvoyée telle quelle (même empreinte) ne crée
     * pas de nouveau fichier.
     */
    /** Type annoncé par une data URL ({@code data:image/png;base64,…}), ou {@code null}. */
    private static String typeDataUrl(String dataUrl) {
        int virgule = dataUrl == null ? -1 : dataUrl.indexOf(',');
        return dataUrl != null && dataUrl.startsWith("data:") && virgule > 5 ? dataUrl.substring(5, virgule).split(";")[0] : null;
    }

    /** Octets d'une data URL enregistrée ; {@code null} si vide ou illisible (rien à vider ni à garder). */
    private static byte[] decoderDataUrl(String dataUrl) {
        if (dataUrl == null || dataUrl.isBlank()) {
            return null;
        }
        int virgule = dataUrl.indexOf(',');
        try {
            return java.util.Base64.getDecoder().decode(virgule >= 0 ? dataUrl.substring(virgule + 1) : dataUrl);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private FichierService.ChangementPlace preparerSignature(SignatureClient signature, String ancienId) {
        String dataUrl = signature == null ? null : signature.getDataUrl();
        if (dataUrl == null || dataUrl.isBlank()) {
            boolean inchangee = signature != null && ancienId != null && ancienId.equals(signature.getFichierId());
            return ancienId == null || inchangee ? FichierService.ChangementPlace.AUCUN
                    : new FichierService.ChangementPlace(null, true);
        }
        int virgule = dataUrl.indexOf(',');
        byte[] octets;
        try {
            octets = java.util.Base64.getDecoder().decode(virgule >= 0 ? dataUrl.substring(virgule + 1) : dataUrl);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Signature illisible (data URL attendue)");
        }
        if (ancienId != null && fichiers.parId(ancienId)
                .map(f -> f.getSha256().equals(StockageFichiersGridFs.sha256Hex(octets))).orElse(false)) {
            return FichierService.ChangementPlace.AUCUN;
        }
        String mime = dataUrl.startsWith("data:") && virgule > 5 ? dataUrl.substring(5, virgule).split(";")[0] : null;
        return new FichierService.ChangementPlace(fichiers.preparer(octets, "signature", mime, CategorieFichier.SIGNATURE), false);
    }

    /** Fiche, photos et signature en une transaction : les contenus sont déjà dans GridFS (lot 1 / 1i). */
    private FicheIntervention enregistrer(FicheIntervention entity, List<PhotoPreparee> nouvelles, List<String> retirees,
                                          FichierService.ChangementPlace signature, String signatureAvant,
                                          String dataUrlAvant) {
        List<PhotoInterventionFichier> base = new ArrayList<>(entity.getPhotos() == null ? List.of() : entity.getPhotos());
        // Signature enregistrée avant 1i (data URL) : copiée au premier accès si aucun fichier ne la garde.
        byte[] octetsAvant = decoderDataUrl(dataUrlAvant);
        FichierService.ContenuPrepare reprise = octetsAvant == null ? null : fichiers.preparerReprise(octetsAvant,
                "signature", typeDataUrl(dataUrlAvant), TypeProprietaireFichier.INTERVENTION, entity.getId(), signature);
        return executeur.executer(() -> {
            List<PhotoInterventionFichier> finales = new ArrayList<>(base);
            for (PhotoPreparee p : nouvelles) {
                Fichier f = fichiers.poser(p.contenu(), TypeProprietaireFichier.INTERVENTION, entity.getId(),
                        CategorieFichier.PHOTO, "photos", null);
                finales.add(PhotoInterventionFichier.builder()
                        .nomFichier(f.getNomOriginal())
                        .mimeType(f.getMimeType())
                        .tailleOctets(f.getTaille())
                        .moment(p.moment())
                        .legende(p.legende())
                        .fichierId(f.getId())
                        .build());
            }
            entity.setPhotos(finales);
            retirees.forEach(id -> fichiers.marquerRetire(id, "Photo retirée depuis la fiche d'intervention"));
            FichierService.PlaceAppliquee sig = fichiers.appliquer(signature, signatureAvant,
                    TypeProprietaireFichier.INTERVENTION, entity.getId(), CategorieFichier.SIGNATURE, "signatureClient",
                    "Signature retirée depuis la fiche d'intervention");
            boolean vider = octetsAvant == null || fichiers.reprendreEtVider(octetsAvant, reprise,
                    sig.change() ? sig : new FichierService.PlaceAppliquee(false, signatureAvant, null, null, 0),
                    signatureAvant, TypeProprietaireFichier.INTERVENTION, entity.getId(), CategorieFichier.SIGNATURE,
                    "signatureClient", "Signature retirée depuis la fiche d'intervention");
            if (entity.getSignatureClient() != null) {
                entity.getSignatureClient().setFichierId(sig.change() ? sig.fichierId() : signatureAvant);
                entity.getSignatureClient().setDataUrl(vider ? null : dataUrlAvant);
            }
            return repository.save(entity);
        });
    }

    /** DTO de la fiche ; la signature est rendue à l'écran en data URL, lue dans GridFS (lot 1 / 1i). */
    private FicheInterventionDto versDto(FicheIntervention entity) {
        FicheInterventionDto dto = mapper.toDto(entity);
        SignatureClient sig = entity.getSignatureClient();
        if (sig != null && (sig.getDataUrl() == null || sig.getDataUrl().isBlank()) && sig.getFichierId() != null) {
            SignatureClient copie = SignatureClient.builder().nom(sig.getNom()).fonction(sig.getFonction())
                    .date(sig.getDate()).build();
            fichiers.parId(sig.getFichierId()).ifPresent(f -> fichiers.octetsActifs(f.getId()).ifPresent(o ->
                    copie.setDataUrl("data:" + f.getMimeType() + ";base64," + java.util.Base64.getEncoder().encodeToString(o))));
            dto.setSignatureClient(copie);
        }
        return dto;
    }
    private Integer calculerDuree(LocalDateTime debut, LocalDateTime fin) {
        if (debut == null || fin == null || fin.isBefore(debut)) {
            return null;
        }
        return (int) Duration.between(debut, fin).toMinutes();
    }
}