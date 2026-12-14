package com.example.Pointage_Cleanic.services.parametres;

import com.example.Pointage_Cleanic.Dto.parametres.ElementListeDto;
import com.example.Pointage_Cleanic.Dto.parametres.ElementListeRequest;
import com.example.Pointage_Cleanic.Dto.parametres.ListeChoixDto;
import com.example.Pointage_Cleanic.Enum.audit.ActionAudit;
import com.example.Pointage_Cleanic.configurations.ExecuteurTransactionnel;
import com.example.Pointage_Cleanic.entities.parametres.ElementListe;
import com.example.Pointage_Cleanic.exception.ParametreException;
import com.example.Pointage_Cleanic.repositories.parametres.ElementListeRepository;
import com.example.Pointage_Cleanic.services.audit.JournalAudit;
import com.example.Pointage_Cleanic.services.terrain.CurrentUserProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Listes de choix datées (lot 1 / 1c, D7).
 *
 * <ul>
 *   <li>{@code dateDebut} passée interdite hors migration (422 {@code DATE_EFFET_PASSEE}) ;</li>
 *   <li>un élément ne se supprime pas : il se clôture à une date (aujourd'hui au plus tôt), avec
 *       un motif ; le libellé, l'ordre et les attributs se corrigent (tracé) ;</li>
 *   <li>code unique dans sa liste (409 {@code DOUBLON}) ;</li>
 *   <li>chaque écriture a sa ligne d'audit, dans sa transaction.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ListeChoixService {

    static final String OBJET_AUDIT = "LISTE_CHOIX";
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{1,60}");
    private static final int MOTIF_MIN = 10;

    private final ElementListeRepository repository;
    private final CatalogueListes catalogue;
    private final ExecuteurTransactionnel executeur;
    private final JournalAudit journal;
    private final CurrentUserProvider utilisateur;
    private final Clock clock;

    public LocalDate aujourdhui() {
        return LocalDate.now(clock);
    }

    /** Toutes les listes d'un module, avec tous leurs éléments (écran « Seuils et listes »). */
    public List<ListeChoixDto> listesDuModule(String module) {
        return catalogue.duModule(module).stream().map(d -> liste(d.id(), null)).toList();
    }

    /**
     * Une liste ; avec une date, seulement les éléments proposés ce jour-là (sélecteurs des
     * écrans métier), sans date tous les éléments.
     */
    public ListeChoixDto liste(String id, LocalDate date) {
        CatalogueListes.DefinitionListe d = catalogue.definition(id);
        LocalDate aujourdhui = aujourdhui();
        List<ElementListeDto> elements = repository.findByListeOrderByOrdreAscLibelleAsc(id).stream()
                .filter(e -> date == null || e.valableLe(date))
                .map(e -> versDto(e, aujourdhui))
                .toList();
        return new ListeChoixDto(d.id(), d.libelle(), d.module(), d.attributs(), elements);
    }

    /** Vrai si {@code code} est un élément de {@code liste} proposé le jour {@code date} (écritures métier). */
    public boolean estValable(String liste, String code, LocalDate date) {
        if (code == null || code.isBlank()) {
            return false;
        }
        return repository.findByListeAndCode(liste, code).filter(e -> e.valableLe(date)).isPresent();
    }

    /** Libellés de tous les éléments d'une liste, par code (affichage ; un élément clôturé garde son libellé). */
    public Map<String, String> libelles(String liste) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        repository.findByListeOrderByOrdreAscLibelleAsc(liste).forEach(e -> m.put(e.getCode(), e.getLibelle()));
        return m;
    }

    public ElementListeDto ajouter(String liste, ElementListeRequest r) {
        CatalogueListes.DefinitionListe d = catalogue.definition(liste);
        String code = codeValide(r.code());
        LocalDate debut = r.dateDebut() != null ? r.dateDebut() : aujourdhui();
        if (debut.isBefore(aujourdhui())) {
            throw ParametreException.dateEffetPassee(
                    "Date de début passée : " + debut + ". Un élément est proposé à partir d'aujourd'hui au plus tôt.");
        }
        ElementListe e = ElementListe.builder()
                .liste(liste).code(code).libelle(r.libelle().strip())
                .ordre(r.ordre() != null ? r.ordre() : 0)
                .attributs(attributs(d, r.attributs()))
                .dateDebut(debut).actif(true)
                .creePar(utilisateur.currentUserId()).creeLe(LocalDateTime.now(clock))
                .build();
        ElementListe sauve = executeur.executer(() -> {
            ElementListe s = repository.save(e); // (liste, code) en double : 409 DOUBLON
            journal.enregistrer(ActionAudit.CREATION, OBJET_AUDIT, s.getId(), liste + ":" + code, null, s, null);
            return s;
        });
        return versDto(sauve, aujourdhui());
    }

    /** Corrige le libellé, l'ordre et les attributs ; le code et les dates ne changent pas. */
    public ElementListeDto modifier(String id, ElementListeRequest r) {
        ElementListe sauve = executeur.executer(() -> {
            ElementListe e = charger(id);
            CatalogueListes.DefinitionListe d = catalogue.definition(e.getListe());
            ElementListe avant = copie(e);
            e.setLibelle(r.libelle().strip());
            if (r.ordre() != null) {
                e.setOrdre(r.ordre());
            }
            if (r.attributs() != null) {
                e.setAttributs(attributs(d, r.attributs()));
            }
            ElementListe s = repository.save(e);
            journal.enregistrer(ActionAudit.MODIFICATION, OBJET_AUDIT, s.getId(), s.getListe() + ":" + s.getCode(),
                    avant, s, null);
            return s;
        });
        return versDto(sauve, aujourdhui());
    }

    /** Clôture : à partir de {@code dateFin} (aujourd'hui au plus tôt), l'élément n'est plus proposé. */
    public ElementListeDto cloturer(String id, LocalDate dateFin, String motif) {
        String m = motif == null ? "" : motif.strip();
        if (m.length() < MOTIF_MIN) {
            throw ParametreException.invalide("Le motif est obligatoire (au moins " + MOTIF_MIN + " caractères).");
        }
        LocalDate fin = dateFin != null ? dateFin : aujourdhui();
        if (fin.isBefore(aujourdhui())) {
            throw ParametreException.dateEffetPassee("Date de clôture passée : " + fin + ".");
        }
        String auteur = utilisateur.currentUserId();
        ElementListe sauve = executeur.executer(() -> {
            ElementListe e = charger(id);
            if (!e.isActif()) {
                throw ParametreException.versionEnVigueur("Cet élément est déjà clôturé.");
            }
            if (!fin.isAfter(e.getDateDebut()) && e.getDateDebut().isAfter(aujourdhui())) {
                throw ParametreException.invalide("La clôture doit suivre la date de début (" + e.getDateDebut() + ").");
            }
            ElementListe avant = copie(e);
            e.setActif(false);
            e.setDateFin(fin);
            e.setMotifCloture(m);
            e.setCloturePar(auteur);
            e.setClotureLe(LocalDateTime.now(clock));
            ElementListe s = repository.save(e);
            journal.enregistrer(ActionAudit.DESACTIVATION, OBJET_AUDIT, s.getId(), s.getListe() + ":" + s.getCode(),
                    avant, s, m);
            return s;
        });
        return versDto(sauve, aujourdhui());
    }

    private ElementListe charger(String id) {
        return repository.findById(id)
                .orElseThrow(() -> ParametreException.inconnu("Élément de liste introuvable : " + id));
    }

    private static String codeValide(String code) {
        String c = code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(c).matches()) {
            throw ParametreException.invalide("Code obligatoire : lettres majuscules, chiffres et _ (60 au plus).");
        }
        return c;
    }

    private static Map<String, Object> attributs(CatalogueListes.DefinitionListe d, Map<String, Object> brut) {
        Map<String, Object> a = new LinkedHashMap<>();
        if (brut != null) {
            brut.forEach((k, v) -> {
                if (!d.attributs().contains(k)) {
                    throw ParametreException.invalide("Attribut inconnu pour la liste " + d.id() + " : " + k);
                }
                a.put(k, v);
            });
        }
        return a;
    }

    static ElementListeDto versDto(ElementListe e, LocalDate aujourdhui) {
        String statut = e.valableLe(aujourdhui) ? "PROPOSE"
                : e.getDateDebut().isAfter(aujourdhui) ? "A_VENIR" : "CLOTURE";
        return new ElementListeDto(e.getId(), e.getListe(), e.getCode(), e.getLibelle(), e.getOrdre(),
                e.getDateDebut(), e.getDateFin(), e.getAttributs(), statut, e.getMotifCloture());
    }

    private static ElementListe copie(ElementListe e) {
        return ElementListe.builder().id(e.getId()).liste(e.getListe()).code(e.getCode()).libelle(e.getLibelle())
                .ordre(e.getOrdre()).actif(e.isActif()).dateDebut(e.getDateDebut()).dateFin(e.getDateFin())
                .attributs(e.getAttributs() == null ? null : new LinkedHashMap<>(e.getAttributs()))
                .creePar(e.getCreePar()).creeLe(e.getCreeLe()).motifCloture(e.getMotifCloture())
                .cloturePar(e.getCloturePar()).clotureLe(e.getClotureLe()).version(e.getVersion()).build();
    }
}
