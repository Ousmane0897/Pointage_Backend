package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation.EtatTelephone;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Fiches du Personnel (lot 1 / 1d, conception §3.1 « doublons internes »), ChangeUnit 0031,
 * transactionnelle et rejouable. Précède l'index unique du téléphone ({@code 0113}).
 *
 * <ul>
 *   <li>{@code version = 0} sur les fiches qui n'en ont pas (verrou optimiste de 1d, même raison
 *       que la 0011) ;</li>
 *   <li>téléphone ramené au format E.164 {@code +221…} (décision du 09/12) ; un format non
 *       reconnu est retiré de {@code telephone} et gardé dans {@code telephoneOrigine}
 *       ({@code TELEPHONE_NON_NORMALISABLE}) ;</li>
 *   <li>téléphone porté par plusieurs fiches : retiré de toutes, gardé dans
 *       {@code telephoneOrigine} ({@code TELEPHONE_EN_DOUBLE}, écart 5 accepté le 09/12) ;</li>
 *   <li>doublons probables sur le matricule, le code agent, et nom + prénom + date de naissance :
 *       rapportés et ouverts dans {@code rapprochements} ({@code DOUBLON_FICHE}), <b>sans fusion</b>
 *       (§3.0 règle 1). Une décision {@code IGNORER} (fiches distinctes), prise à l'écran ou dans
 *       le fichier {@code 0031-dossiers-normalisation.csv} (id de la première fiche du groupe), clôt
 *       le cas.</li>
 * </ul>
 * Rapport : comptages et ids seulement, aucune valeur personnelle. Écrit seulement s'il y a eu une
 * modification ou un doublon (une base déjà migrée ne reçoit aucune écriture).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DossiersNormalisationMigration {

    public static final String ID = "0031-dossiers-normalisation";
    /** Motif d'un groupe de fiches au même téléphone (cas tranché au panneau « Cas à trancher »). */
    public static final String TELEPHONE_EN_DOUBLE = "TELEPHONE_EN_DOUBLE";
    static final String DOSSIERS = "dossiers_employes";

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;

    public void executer() {
        executer(decisions.charger(ID));
    }

    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        long versionnes = mongoTemplate.updateMulti(Query.query(Criteria.where("version").exists(false)),
                Update.update("version", 0L), DOSSIERS).getModifiedCount();
        if (versionnes > 0) {
            c.fixer("versionInitialePosee", (int) versionnes);
        }

        Query q = new Query();
        q.fields().include("matricule", "agentId", "nom", "prenom", "dateNaissance", "telephone", "telephoneOrigine");
        List<Document> fiches = mongoTemplate.find(q, Document.class, DOSSIERS);
        if (fiches.isEmpty() && versionnes == 0) {
            return;
        }
        c.fixer("fiches", fiches.size());

        // 1. Téléphones : normalisation, puis retrait des valeurs en double.
        Map<String, List<Document>> parTelephone = new TreeMap<>();
        for (Document f : fiches) {
            String brut = f.getString("telephone");
            Normalisation.Telephone t = Normalisation.telephone(brut);
            if (t.etat() == EtatTelephone.VIDE) {
                continue;
            }
            if (t.etat() == EtatTelephone.NON_NORMALISABLE) {
                ecrireTelephone(f, null, brut);
                c.compter("telephonesNonNormalisables");
                c.rejeter(new RapportMigration.Rejet(DOSSIERS, id(f), "TELEPHONE_NON_NORMALISABLE", List.of()));
                continue;
            }
            parTelephone.computeIfAbsent(t.valeur(), k -> new ArrayList<>()).add(f);
            if (!t.valeur().equals(brut)) {
                f.put("_telephoneNormalise", t.valeur());
            }
        }
        for (List<Document> groupe : parTelephone.values()) {
            if (groupe.size() == 1) {
                Document f = groupe.get(0);
                String normalise = f.getString("_telephoneNormalise");
                if (normalise != null) {
                    ecrireTelephone(f, normalise, null);
                    c.compter("telephonesNormalises");
                }
                continue;
            }
            List<String> ids = groupe.stream().map(DossiersNormalisationMigration::id).sorted().toList();
            for (Document f : groupe) {
                ecrireTelephone(f, null, f.getString("telephone"));
                c.compter("telephonesRetiresDoublon");
            }
            signalerGroupe(TELEPHONE_EN_DOUBLE, ids, fichier, c);
        }

        // 2. Doublons probables : signalés, jamais fusionnés.
        doublons(fiches, f -> texte(f.getString("matricule")), "DOUBLON_MATRICULE", fichier, c);
        doublons(fiches, f -> texte(f.getString("agentId")), "DOUBLON_AGENT_ID", fichier, c);
        doublons(fiches, f -> {
            String nom = Normalisation.nomComplet(f.getString("nom"), f.getString("prenom"));
            Object naissance = f.get("dateNaissance");
            return nom.isEmpty() || naissance == null ? "" : nom + "|" + naissance;
        }, "DOUBLON_NOM_NAISSANCE", fichier, c);

        if (versionnes == 0 && c.rejets().isEmpty() && !c.comptages().containsKey("telephonesNormalises")) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }

    private void doublons(List<Document> fiches, Function<Document, String> cle, String motif,
                          Map<String, DecisionsMigration.Decision> fichier, RapportMigration.Contenu c) {
        Map<String, List<String>> groupes = new LinkedHashMap<>();
        for (Document f : fiches) {
            String k = cle.apply(f);
            if (!k.isEmpty()) {
                groupes.computeIfAbsent(k, x -> new ArrayList<>()).add(id(f));
            }
        }
        groupes.values().stream().filter(ids -> ids.size() > 1)
                .forEach(ids -> signalerGroupe(motif, ids.stream().sorted().toList(), fichier, c));
    }

    /** Un groupe = un cas, désigné par l'id de sa première fiche ; candidats = toutes ses fiches. */
    private void signalerGroupe(String motif, List<String> ids, Map<String, DecisionsMigration.Decision> fichier,
                                RapportMigration.Contenu c) {
        String objetId = motif + ":" + ids.get(0);
        c.ajouter(RapportMigration.Contenu.cle("fichesEnDoublon", motif), ids.size());
        DecisionsMigration.Decision d = fichier.get(objetId);
        if (d != null && d.action() == DecisionsMigration.Action.IGNORER) {
            c.compter("groupesDeclaresDistincts");
            attente.clore(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, objetId,
                    com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement.Decision.builder()
                            .action("IGNORER").motif("Fichier de décisions " + ID).build());
            return;
        }
        if (attente.decision(NatureRapprochement.DOUBLON_FICHE, DOSSIERS, objetId) != null) {
            c.compter("groupesDejaTranches");
            return;
        }
        c.rejeter(new RapportMigration.Rejet(DOSSIERS, ids.get(0), motif, ids));
        attente.signaler(NatureRapprochement.DOUBLON_FICHE, ID, DOSSIERS, objetId, motif, ids);
    }

    private void ecrireTelephone(Document f, String telephone, String origine) {
        Update u = new Update();
        if (telephone == null) {
            u.unset("telephone");
        } else {
            u.set("telephone", telephone);
        }
        if (origine != null) {
            u.set("telephoneOrigine", origine);
        }
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(f.get("_id"))), u, DOSSIERS);
    }

    private static String texte(String v) {
        return v == null ? "" : v.strip();
    }

    private static String id(Document f) {
        return String.valueOf(f.get("_id"));
    }
}
