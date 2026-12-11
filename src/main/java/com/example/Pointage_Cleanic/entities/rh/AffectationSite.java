package com.example.Pointage_Cleanic.entities.rh;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Affectation d'un employé à un site : tranche horaire, période de présence et
 * semaine ouvrée — ces trois informations étant <b>propres au site</b> (un agent
 * multi-sites peut y être arrivé à des dates différentes et n'y pas travailler les
 * mêmes jours). Sous-document embarqué dans {@link DossierEmploye} (calqué sur
 * {@link ContactUrgence}).
 * <p>
 * Les horaires sont stockés au format {@code "HH:mm"} (ex. « 06:00 »). Ils sont
 * facultatifs : {@code horaireDebut} et {@code horaireFin} peuvent être null.
 * Lorsqu'ils sont tous deux présents, {@code horaireDebut} doit être
 * strictement antérieur à {@code horaireFin} (validé côté service).
 * <p>
 * <b>Période et semaine ouvrée.</b> {@code dateEntree} est l'arrivée de l'employé
 * <i>sur ce site</i> — à ne pas confondre avec {@code DossierEmploye.dateEmbauche},
 * son entrée dans l'entreprise. {@code dateSortie} absente signifie « toujours en
 * poste sur ce site ». Les deux bornes sont facultatives : l'import bulk et le repli
 * {@link com.example.Pointage_Cleanic.util.SiteAffecteUtils#affectationsDepuisSiteAffecte}
 * produisent des affectations sans aucune date, et les refuser casserait ces flux.
 * <p>
 * {@code joursTravail} est porté en {@code String} (nullable), comme le champ
 * homonyme de {@link DossierEmploye}, et validé contre l'enum
 * {@link com.example.Pointage_Cleanic.Enum.rh.JoursTravail} côté service. Il est nul
 * sur les dossiers antérieurs ; les consommateurs appliquent alors l'échelle de
 * replis « par site → par employé → aucun filtrage » (voir
 * {@link com.example.Pointage_Cleanic.services.rh.PlanningAffectationResolver}).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AffectationSite {

    /**
     * Identité stable de la ligne, posée par
     * {@link com.example.Pointage_Cleanic.util.AffectationSiteUtils#assurerIds}.
     * <p>
     * Sous-document embarqué : pas de {@code @Id}, l'identité Mongo reste celle du
     * dossier. Ce champ existe parce que la liste est <b>remplacée en bloc</b> à
     * chaque écriture — sans lui, aucune ligne ne survit à un enregistrement en tant
     * qu'objet identifiable. Nul sur les dossiers antérieurs au backfill.
     * <p>
     * ⚠ Ne PAS s'en servir pour rapprocher l'ancienne et la nouvelle liste dans
     * {@code DossierEmployeService} : un client qui ne le renverrait pas contournerait
     * la garde. Le rapprochement se fait sur la clé naturelle ({@link
     * com.example.Pointage_Cleanic.util.AffectationSiteUtils#signature}).
     */
    private String id;

    /**
     * Site du référentiel (lot 1 / 1d, D8, conception §3.2) : la référence qui fait foi. Posé par le
     * serveur à l'écriture (choisi dans {@code /api/referentiels/sites}, ou libellé rattaché par
     * {@link com.example.Pointage_Cleanic.services.referentiels.ResolutionSites}) et par la
     * migration {@code 0030}. Nul seulement sur une affectation close dont le libellé n'a pas pu
     * être rattaché (historique), ou en attente d'une décision ({@code rapprochements}).
     */
    private String siteId;
    /**
     * Libellé du site, pour l'affichage et les consommateurs encore par nom (pointage, lot 2) :
     * nom du site du référentiel à chaque écriture, jamais une saisie libre.
     */
    private String site;
    /** Libellé saisi avant 1d, conservé par la migration {@code 0030} quand elle pose {@link #siteId}. */
    private String siteLibelleOrigine;
    private String horaireDebut;
    private String horaireFin;

    /** Arrivée de l'employé SUR CE SITE (≠ {@code DossierEmploye.dateEmbauche}). */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateEntree;

    /** Départ de ce site. Null ⇒ l'employé y est toujours en poste. */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateSortie;

    /** Semaine ouvrée PROPRE À CE SITE : LUN_VEN, LUN_SAM ou LUN_DIM. Nullable. */
    private String joursTravail;

    /**
     * Jour de repos hebdomadaire sur ce site.
     *
     * <p><b>Convention : celle de {@code Date.getDay()} côté front</b> — 0 = dimanche,
     * 1 = lundi … 6 = samedi. Elle coïncide avec {@link java.time.DayOfWeek#getValue()} pour lundi à
     * samedi ; seul dimanche diffère (0 ici, 7 en ISO). Les deux valeurs sont acceptées en
     * lecture, ce qui évite qu'une écriture directe en base au format ISO ne passe
     * inaperçue.
     *
     * <p>⚠ <b>Null ⇒ rien n'est retiré.</b> Un site en {@code LUN_SAM} conserve donc son
     * repos implicite du dimanche, et tout le parc existant garde le comportement qu'il
     * avait avant l'introduction du champ. Il n'est saisi que pour les sites qui dérogent —
     * un restaurant ouvert le dimanche, dont les agents se reposent un autre jour.
     *
     * <p>⚠ Sans {@code @NotNull}, pour la même raison que {@code dateEntree} et
     * {@code joursTravail} : l'import bulk et le repli {@code affectationsDepuisSiteAffecte}
     * produisent des affectations incomplètes, et l'exiger casserait ces deux flux.
     *
     * <p>⚠ <b>Ne s'applique qu'aux rythmes de plus de cinq jours.</b> En {@code LUN_VEN}, la
     * semaine porte déjà ses deux jours de repos ; en retirer un troisième donnerait une
     * semaine de quatre jours. La garde est dans
     * {@link com.example.Pointage_Cleanic.services.rh.PlanningAffectationResolver}, pour
     * qu'une valeur restée en base sur un rythme changé après coup reste sans effet.
     *
     * <p>⚠ Le jour de repos est <b>fixe</b> par agent et par site : il ne tourne pas d'une
     * semaine à l'autre. Un roulement demanderait un planning de repos hebdomadaire, qui
     * rendrait ce champ caduc plutôt que faux.
     */
    private Integer jourRepos;

    /**
     * Jours travaillés explicites sur ce site, en indices {@code Date.getDay()} côté front
     * (0 = dimanche, 1 = lundi … 6 = samedi) — la convention de {@link #jourRepos}.
     *
     * <p>⚠ <b>Non vide ⇒ fait seule autorité.</b> Ni {@code joursTravail} ni
     * {@code jourRepos} ne s'y appliquent : la liste <i>est</i> la semaine ouvrée. C'est le
     * cas de l'agent qui ne vient que le lundi, le mercredi et le vendredi — un rythme que
     * les trois valeurs préréglées ne peuvent pas exprimer, et qui le faisait compter
     * ABSENT les quatre autres jours.
     *
     * <p>⚠ <b>Null ou vide ⇒ comportement antérieur strictement inchangé</b> (échelle de
     * replis « par site → par employé → aucun filtrage »). Tout le parc existant est donc
     * neutre, sans migration.
     *
     * <p>⚠ Sans {@code @NotNull}, pour la même raison que {@code dateEntree} et
     * {@code joursTravail} : l'import bulk et le repli {@code affectationsDepuisSiteAffecte}
     * produisent des affectations incomplètes, et l'exiger casserait ces deux flux.
     *
     * <p>⚠ Le 7 ISO est toléré en lecture pour dimanche, comme {@link #jourRepos} : une
     * écriture directe en base à ce format ne doit pas passer inaperçue. Les écritures
     * passant par l'API sont normalisées (7 → 0, dédoublonnées, triées) par
     * {@code DossierEmployeService}.
     *
     * <p>⚠ Jours <b>fixes</b>, comme {@link #jourRepos} : aucune rotation d'une semaine à
     * l'autre. Un roulement demanderait un planning hebdomadaire, qui rendrait ce champ
     * caduc plutôt que faux.
     */
    private List<Integer> joursSemaine;
}
