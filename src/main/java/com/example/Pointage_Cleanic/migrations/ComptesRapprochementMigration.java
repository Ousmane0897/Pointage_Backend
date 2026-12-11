package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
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

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rapprochement des comptes sans fiche du Personnel (lot 1 / 1d, repris de 1g), ChangeUnit 0034,
 * transactionnelle et rejouable. Passe après la 0032 (fiches complétées par le legacy).
 *
 * <p>Pour chaque compte INTERNE marqué {@code aRelier} (rapport de la 0025), Directrice comprise :
 * <ol>
 *   <li>décision du fichier {@code 0034-comptes-rapprochement.csv} (clé = id du compte ; seule
 *       l'action {@code LIER} s'applique à un compte, les autres se tranchent à l'écran) ; un cas déjà
 *       tranché à l'écran n'est pas repris ;</li>
 *   <li>critères, dans l'ordre : matricule (si l'ancien document {@code utilisateur} en porte un),
 *       e-mail normalisé, téléphone E.164 ;</li>
 *   <li>le premier critère qui désigne des fiches décide : plusieurs fiches → {@code
 *       FICHES_MULTIPLES} ; une fiche déjà rattachée à un autre compte → {@code FICHE_DEJA_LIEE} ;
 *       un autre critère qui désigne une autre fiche → {@code CRITERES_CONTRADICTOIRES} ; aucun
 *       critère → {@code AUCUNE_FICHE} ;</li>
 *   <li>lien : {@code employeId}, {@code aRelier = false}, prénom, nom et poste relus dans la fiche.</li>
 * </ol>
 * Rejets au rapport (ids seulement) et dans {@code rapprochements} (nature {@code COMPTE}), repris
 * par l'écran Paramètres et accès › Rapprochement des comptes. Aucun compte n'est supprimé.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ComptesRapprochementMigration {

    public static final String ID = "0034-comptes-rapprochement";
    static final String COMPTES = "comptes";
    static final String DOSSIERS = "dossiers_employes";
    static final List<String> SOURCES_ANCIENNES = List.of("archive_utilisateur", "utilisateur");

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    public void executer() {
        executer(decisions.charger(ID));
    }

    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        List<Compte> aRelier = mongoTemplate.find(new Query(Criteria.where("aRelier").is(true)
                .and("type").is(TypeCompte.INTERNE)), Compte.class);
        if (aRelier.isEmpty()) {
            return;
        }
        Fiches fiches = new Fiches(mongoTemplate.findAll(Document.class, DOSSIERS));
        Set<String> fichesLiees = new HashSet<>();
        mongoTemplate.find(new Query(Criteria.where("employeId").ne(null)), Compte.class)
                .forEach(c -> fichesLiees.add(c.getEmployeId()));

        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (Compte compte : aRelier) {
            c.compter("comptesARelier");
            if (attente.decision(NatureRapprochement.COMPTE, COMPTES, compte.getId()) != null) {
                c.compter("dejaTranchesEcran");
                continue;
            }
            DecisionsMigration.Decision d = fichier.get(compte.getId());
            if (d != null) {
                if (d.action() == Action.LIER && fiches.parId.containsKey(d.idCible())
                        && !fichesLiees.contains(d.idCible())) {
                    lier(compte, fiches.parId.get(d.idCible()), fichesLiees, c, "lieParDecisionFichier");
                } else {
                    rejeter(compte, "DECISION_NON_APPLICABLE", d.idCible() == null ? List.of() : List.of(d.idCible()), c);
                }
                continue;
            }

            // Critères disponibles, dans l'ordre (seulement ceux que le compte renseigne).
            Map<String, List<String>> criteres = new LinkedHashMap<>();
            String matricule = matriculeAncien(compte.getId());
            if (matricule != null) {
                criteres.put("matricule", fiches.parMatricule.getOrDefault(matricule, List.of()));
            }
            String email = Normalisation.email(compte.email());
            if (!email.isEmpty()) {
                criteres.put("email", fiches.parEmail.getOrDefault(email, List.of()));
            }
            String tel = Normalisation.telephone(compte.getIdentifiants() == null ? null
                    : compte.getIdentifiants().getTelephone()).valeur();
            if (tel != null) {
                criteres.put("telephone", fiches.parTelephone.getOrDefault(tel, List.of()));
            }

            Map.Entry<String, List<String>> decisif = criteres.entrySet().stream()
                    .filter(e -> !e.getValue().isEmpty()).findFirst().orElse(null);
            if (decisif == null) {
                rejeter(compte, "AUCUNE_FICHE", List.of(), c);
                continue;
            }
            List<String> candidats = decisif.getValue();
            if (candidats.size() > 1) {
                rejeter(compte, "FICHES_MULTIPLES", candidats, c);
                continue;
            }
            String ficheId = candidats.get(0);
            Set<String> autres = new HashSet<>();
            criteres.values().forEach(autres::addAll);
            autres.remove(ficheId);
            if (!autres.isEmpty()) {
                List<String> tous = new ArrayList<>(List.of(ficheId));
                tous.addAll(autres);
                rejeter(compte, "CRITERES_CONTRADICTOIRES", tous, c);
                continue;
            }
            if (fichesLiees.contains(ficheId)) {
                rejeter(compte, "FICHE_DEJA_LIEE", List.of(ficheId), c);
                continue;
            }
            lier(compte, fiches.parId.get(ficheId), fichesLiees, c, "lieParCritere" + Character.toUpperCase(decisif.getKey().charAt(0)) + decisif.getKey().substring(1));
        }
        if (!c.comptages().containsKey("lies") && c.rejets().isEmpty()) {
            return;
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }

    private void lier(Compte compte, Document fiche, Set<String> fichesLiees, RapportMigration.Contenu c, String parQuoi) {
        String ficheId = String.valueOf(fiche.get("_id"));
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(compte.getId()).and("aRelier").is(true)),
                new Update().set("employeId", ficheId).set("aRelier", false)
                        .set("prenom", fiche.getString("prenom"))
                        .set("nom", fiche.getString("nom"))
                        .set("poste", fiche.getString("poste")),
                Compte.class);
        fichesLiees.add(ficheId);
        c.compter("lies");
        c.compter(parQuoi);
        attente.clore(NatureRapprochement.COMPTE, COMPTES, compte.getId(), Rapprochement.Decision.builder()
                .action("LIER").cibleId(ficheId).motif("Migration " + ID).le(clock.instant()).build());
    }

    private void rejeter(Compte compte, String motif, List<String> candidats, RapportMigration.Contenu c) {
        c.rejeter(new RapportMigration.Rejet(COMPTES, compte.getId(), motif, candidats));
        attente.signaler(NatureRapprochement.COMPTE, ID, COMPTES, compte.getId(), motif, candidats);
    }

    /** Matricule de l'ancien document {@code utilisateur} du même id, s'il en portait un. */
    private String matriculeAncien(String compteId) {
        for (String collection : SOURCES_ANCIENNES) {
            // Pas de collectionExists (listCollections, interdit en transaction) : absente = rien trouvé.
            Document ancien = mongoTemplate.findOne(new Query(new Criteria().orOperator(
                    Criteria.where("_id").is(compteId), Criteria.where("_id").is(objectIdOuNull(compteId)))),
                    Document.class, collection);
            if (ancien != null && ancien.getString("matricule") != null && !ancien.getString("matricule").isBlank()) {
                return ancien.getString("matricule").strip();
            }
        }
        return null;
    }

    private static Object objectIdOuNull(String id) {
        return org.bson.types.ObjectId.isValid(id) ? new org.bson.types.ObjectId(id) : id;
    }

    /** Fiches du Personnel indexées par critère (une seule lecture). */
    private static final class Fiches {
        final Map<String, Document> parId = new HashMap<>();
        final Map<String, List<String>> parMatricule = new HashMap<>();
        final Map<String, List<String>> parEmail = new HashMap<>();
        final Map<String, List<String>> parTelephone = new HashMap<>();

        Fiches(List<Document> fiches) {
            for (Document f : fiches) {
                String id = String.valueOf(f.get("_id"));
                parId.put(id, f);
                String matricule = f.getString("matricule");
                if (matricule != null && !matricule.isBlank()) {
                    parMatricule.computeIfAbsent(matricule.strip(), k -> new ArrayList<>()).add(id);
                }
                String email = Normalisation.email(f.getString("email"));
                if (!email.isEmpty()) {
                    parEmail.computeIfAbsent(email, k -> new ArrayList<>()).add(id);
                }
                String tel = Normalisation.telephone(f.getString("telephone")).valeur();
                if (tel != null) {
                    parTelephone.computeIfAbsent(tel, k -> new ArrayList<>()).add(id);
                }
            }
        }
    }
}
