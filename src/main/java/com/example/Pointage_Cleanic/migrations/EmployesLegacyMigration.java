package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.rapprochements.Rapprochement;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration.Action;
import com.example.Pointage_Cleanic.migrations.rapprochement.Normalisation;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapprochementsEnAttente;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Fiches legacy rapprochées des fiches du Personnel (lot 1 / 1d, conception §3.1), ChangeUnit 0032,
 * transactionnelle et rejouable. Sources, dans l'ordre : {@code employes_complet}, puis
 * {@code employes} (miroir de pointage). Source de vérité : {@code dossiers_employes}.
 *
 * <p>Pour chaque document legacy (clé {@code <collection>:<id>}) :
 * <ol>
 *   <li>déjà rapproché ({@code idsHistoriques} d'une fiche) : rien ;</li>
 *   <li>décision du fichier {@code 0032-employes-legacy.csv} ou de l'écran ({@code rapprochements}) :
 *       {@code LIER} (à la fiche désignée), {@code CREER} (nouvelle fiche), {@code IGNORER} (fiche
 *       morte) ;</li>
 *   <li>règle sûre : code agent, sinon matricule, désignant <b>une</b> fiche dont le nom concorde
 *       (Levenshtein ≤ 2, ordre inversé accepté) ; nom différent : {@code AGENTID_NOM_DIVERGENT} ou
 *       {@code MATRICULE_NOM_DIVERGENT} ; valeur non vide contraire sur la naissance, l'e-mail ou le
 *       téléphone : {@code CONFLIT_CHAMP} ;</li>
 *   <li>téléphone ou e-mail seuls, uniques des deux côtés : {@code RAPPROCHEMENT_FAIBLE}, jamais
 *       lié automatiquement ;</li>
 *   <li>rien : {@code ORPHELIN}.</li>
 * </ol>
 * Un lien ajoute la clé à {@code idsHistoriques} et complète les champs <b>vides</b> de la fiche
 * (téléphone, e-mail, naissance, adresse, nationalité, photo), sans jamais écraser. Rejets au
 * rapport (ids seulement) et dans {@code rapprochements} ({@code FICHE_LEGACY}). Aucune fiche n'est
 * fusionnée ni supprimée. Les collections legacy sont ensuite archivées par la 0033.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmployesLegacyMigration {

    public static final String ID = "0032-employes-legacy";
    public static final String EMPLOYES_COMPLET = "employes_complet";
    public static final String EMPLOYES = "employes";
    static final String DOSSIERS = "dossiers_employes";
    /** Archives posées par la 0033 ({@link ArchivageEmployesLegacyMigration}). */
    public static final Map<String, String> ARCHIVES = Map.of(
            EMPLOYES_COMPLET, "archive_employes_complet",
            EMPLOYES, "archive_employes");
    private static final Pattern CODE_AGENT = Pattern.compile("^\\d{4}$");

    private final MongoTemplate mongoTemplate;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;
    private final RapprochementsEnAttente attente;
    private final Clock clock;

    public void executer() {
        executer(decisions.charger(ID));
    }

    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        if (source(EMPLOYES_COMPLET) == null && source(EMPLOYES) == null) {
            return;
        }
        Index index = new Index(mongoTemplate.findAll(Document.class, DOSSIERS));
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        for (String collection : List.of(EMPLOYES_COMPLET, EMPLOYES)) {
            String lue = source(collection);
            if (lue == null) {
                continue;
            }
            for (Document doc : mongoTemplate.findAll(Document.class, lue)) {
                traiter(collection, Legacy.de(collection, doc), index, fichier, c);
            }
        }
        if (!c.comptages().containsKey("lies") && !c.comptages().containsKey("crees") && c.rejets().isEmpty()) {
            return; // tout est déjà rapproché ou tranché : aucune écriture
        }
        rapport.ecrire(ID, c);
        log.info("{} : {}", ID, c.comptages());
    }

    /**
     * Collection à lire : la source, ou son archive (0033) quand elle a déjà été renommée. Une
     * décision prise après le basculement s'applique ainsi en rejouant la migration. Les clés
     * ({@code employes_complet:<id>}) gardent le nom d'origine.
     */
    private String source(String collection) {
        if (nonVide(collection)) {
            return collection;
        }
        String archive = ARCHIVES.get(collection);
        return nonVide(archive) ? archive : null;
    }

    /** Lecture plutôt que {@code listCollections}, interdit dans une transaction (absente = vide). */
    private boolean nonVide(String collection) {
        return mongoTemplate.exists(new Query(), collection);
    }

    private void traiter(String collection, Legacy l, Index index, Map<String, DecisionsMigration.Decision> fichier,
                         RapportMigration.Contenu c) {
        c.compter(EMPLOYES_COMPLET.equals(collection) ? "lusEmployesComplet" : "lusEmployes");
        if (index.parHistorique.containsKey(l.cle)) {
            c.compter("dejaRapproches");
            return;
        }
        // 1. Décisions (fichier, puis écran)
        DecisionsMigration.Decision d = fichier.get(l.cle);
        String action = d != null ? d.action().name() : null;
        String cible = d != null ? d.idCible() : null;
        if (d == null) {
            Rapprochement.Decision ecran = attente.decision(NatureRapprochement.FICHE_LEGACY, collection, l.id);
            if (ecran != null) {
                action = ecran.getAction();
                cible = ecran.getCibleId();
            }
        }
        if (Action.IGNORER.name().equals(action)) {
            c.compter("ignores");
            clore(collection, l.id, "IGNORER", null);
            return;
        }
        if (Action.CREER.name().equals(action)) {
            String id = creer(l, index);
            c.compter("crees");
            clore(collection, l.id, "CREER", id);
            return;
        }
        if (Action.LIER.name().equals(action)) {
            Document fiche = cible == null ? null : index.parId.get(cible);
            if (fiche != null) {
                lier(fiche, l, index, c);
                clore(collection, l.id, "LIER", cible);
                return;
            }
            rejeter(collection, l, "DECISION_FICHE_INCONNUE", List.of(), c);
            return;
        }

        // 2. Règle sûre : code agent, puis matricule
        String motifNom = null;
        Document candidat = null;
        if (!l.agentId.isEmpty() && index.parAgentId.containsKey(l.agentId)) {
            candidat = index.parAgentId.get(l.agentId);
            motifNom = "AGENTID_NOM_DIVERGENT";
        } else if (!l.matricule.isEmpty() && index.parMatricule.containsKey(l.matricule)) {
            candidat = index.parMatricule.get(l.matricule);
            motifNom = "MATRICULE_NOM_DIVERGENT";
        }
        if (candidat != null) {
            String candidatId = String.valueOf(candidat.get("_id"));
            if (!Normalisation.nomsConcordent(l.nom, l.prenom, candidat.getString("nom"), candidat.getString("prenom"))) {
                rejeter(collection, l, motifNom, List.of(candidatId), c);
            } else if (enConflit(l, candidat)) {
                rejeter(collection, l, "CONFLIT_CHAMP", List.of(candidatId), c);
            } else {
                lier(candidat, l, index, c);
                clore(collection, l.id, "LIER", candidatId);
            }
            return;
        }

        // 3. Téléphone ou e-mail seuls : jamais liés automatiquement
        Set<String> faibles = new HashSet<>();
        for (String t : l.telephones) {
            List<Document> f = index.parTelephone.getOrDefault(t, List.of());
            if (f.size() == 1) {
                faibles.add(String.valueOf(f.get(0).get("_id")));
            }
        }
        if (!l.email.isEmpty()) {
            List<Document> f = index.parEmail.getOrDefault(l.email, List.of());
            if (f.size() == 1) {
                faibles.add(String.valueOf(f.get(0).get("_id")));
            }
        }
        rejeter(collection, l, faibles.isEmpty() ? "ORPHELIN" : "RAPPROCHEMENT_FAIBLE", new ArrayList<>(faibles), c);
    }

    /** Valeur non vide de part et d'autre, et différente. */
    private static boolean enConflit(Legacy l, Document fiche) {
        if (l.dateNaissance != null && fiche.get("dateNaissance") != null && !l.dateNaissance.equals(fiche.get("dateNaissance"))) {
            return true;
        }
        String emailFiche = Normalisation.email(fiche.getString("email"));
        if (!l.email.isEmpty() && !emailFiche.isEmpty() && !l.email.equals(emailFiche)) {
            return true;
        }
        String telFiche = Normalisation.telephone(fiche.getString("telephone")).valeur();
        return telFiche != null && !l.telephones.isEmpty() && !l.telephones.contains(telFiche);
    }

    private void lier(Document fiche, Legacy l, Index index, RapportMigration.Contenu c) {
        Object id = fiche.get("_id");
        Update u = new Update().addToSet("idsHistoriques", l.cle);
        String tel = premierTelephoneLibre(l, index, String.valueOf(id));
        if (vide(fiche.get("telephone")) && tel != null) {
            u.set("telephone", tel);
            index.parTelephone.computeIfAbsent(tel, k -> new ArrayList<>()).add(fiche);
            fiche.put("telephone", tel);
        }
        completer(u, fiche, "email", l.emailBrut);
        completer(u, fiche, "dateNaissance", l.dateNaissance);
        completer(u, fiche, "adresse", l.adresse);
        completer(u, fiche, "nationalite", l.nationalite);
        completer(u, fiche, "photo", l.photo);
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(id)), u, DOSSIERS);
        index.parHistorique.put(l.cle, fiche);
        c.compter("lies");
        c.compter(EMPLOYES_COMPLET.equals(l.collection) ? "liesEmployesComplet" : "liesEmployes");
    }

    private String creer(Legacy l, Index index) {
        String id = new ObjectId().toHexString();
        String matricule = !l.matricule.isEmpty() && !index.parMatricule.containsKey(l.matricule)
                ? l.matricule : "LEG-" + l.id;
        Document fiche = new Document("_id", id)
                .append("matricule", matricule)
                .append("nom", l.nom).append("prenom", l.prenom)
                .append("statut", "ACTIF")
                .append("idsHistoriques", List.of(l.cle))
                .append("affectations", List.of())
                .append("version", 0L);
        if (CODE_AGENT.matcher(l.agentId).matches() && !index.parAgentId.containsKey(l.agentId)) {
            fiche.append("agentId", l.agentId);
        }
        String tel = premierTelephoneLibre(l, index, id);
        if (tel != null) {
            fiche.append("telephone", tel);
        }
        if (l.emailBrut != null) {
            fiche.append("email", l.emailBrut);
        }
        if (l.dateNaissance != null) {
            fiche.append("dateNaissance", l.dateNaissance);
        }
        mongoTemplate.insert(fiche, DOSSIERS); // par le template : dans la transaction de la ChangeUnit
        index.ajouter(fiche);
        index.parHistorique.put(l.cle, fiche);
        return id;
    }

    /** Premier téléphone legacy normalisé qu'aucune autre fiche ne porte (index unique). */
    private static String premierTelephoneLibre(Legacy l, Index index, String ficheId) {
        for (String t : l.telephones) {
            List<Document> porteurs = index.parTelephone.getOrDefault(t, List.of());
            if (porteurs.stream().allMatch(f -> ficheId.equals(String.valueOf(f.get("_id"))))) {
                return t;
            }
        }
        return null;
    }

    private static void completer(Update u, Document fiche, String champ, Object valeur) {
        if (vide(fiche.get(champ)) && !vide(valeur)) {
            u.set(champ, valeur);
            fiche.put(champ, valeur);
        }
    }

    private static boolean vide(Object v) {
        return v == null || (v instanceof String s && s.isBlank());
    }

    private void rejeter(String collection, Legacy l, String motif, List<String> candidats, RapportMigration.Contenu c) {
        c.rejeter(new RapportMigration.Rejet(collection, l.id, motif, candidats));
        attente.signaler(NatureRapprochement.FICHE_LEGACY, ID, collection, l.id, motif, candidats);
    }

    private void clore(String collection, String id, String action, String cible) {
        attente.clore(NatureRapprochement.FICHE_LEGACY, collection, id, Rapprochement.Decision.builder()
                .action(action).cibleId(cible).motif("Migration " + ID).le(clock.instant()).build());
    }

    /** Document legacy ramené aux champs utiles au rapprochement. */
    private record Legacy(String collection, String id, String cle, String agentId, String matricule, String nom,
                          String prenom, List<String> telephones, String email, String emailBrut, Object dateNaissance,
                          String adresse, String nationalite, Object photo) {

        static Legacy de(String collection, Document d) {
            String id = String.valueOf(d.get("_id"));
            boolean complet = EMPLOYES_COMPLET.equals(collection);
            String agentId = texte(d.getString("agentId"));
            if (agentId.isEmpty() && !complet) {
                agentId = texte(d.getString("codeSecret"));
            }
            List<String> tels = new ArrayList<>();
            for (String champ : complet ? List.of("telephone1", "telephone2") : List.of("numero")) {
                String t = Normalisation.telephone(d.getString(champ)).valeur();
                if (t != null && !tels.contains(t)) {
                    tels.add(t);
                }
            }
            String emailBrut = complet && !vide(d.getString("email")) ? d.getString("email").strip() : null;
            return new Legacy(collection, id, collection + ":" + id, agentId,
                    complet ? texte(d.getString("matricule")) : "",
                    d.getString("nom"), d.getString("prenom"), tels, Normalisation.email(emailBrut), emailBrut,
                    complet ? d.get("dateNaissance") : null,
                    complet ? d.getString("adresse") : null,
                    complet ? d.getString("nationalite") : null,
                    complet ? d.get("photo") : null);
        }

        private static String texte(String v) {
            return v == null ? "" : v.strip();
        }
    }

    /** Fiches du Personnel indexées en mémoire (une seule lecture). */
    private static final class Index {
        final Map<String, Document> parId = new HashMap<>();
        final Map<String, Document> parAgentId = new HashMap<>();
        final Map<String, Document> parMatricule = new HashMap<>();
        final Map<String, List<Document>> parTelephone = new HashMap<>();
        final Map<String, List<Document>> parEmail = new HashMap<>();
        final Map<String, Document> parHistorique = new HashMap<>();

        Index(List<Document> fiches) {
            fiches.forEach(this::ajouter);
        }

        void ajouter(Document f) {
            parId.put(String.valueOf(f.get("_id")), f);
            String agentId = f.getString("agentId");
            if (agentId != null && !agentId.isBlank()) {
                parAgentId.put(agentId.strip(), f);
            }
            String matricule = f.getString("matricule");
            if (matricule != null && !matricule.isBlank()) {
                parMatricule.put(matricule.strip(), f);
            }
            String tel = Normalisation.telephone(f.getString("telephone")).valeur();
            if (tel != null) {
                parTelephone.computeIfAbsent(tel, k -> new ArrayList<>()).add(f);
            }
            String email = Normalisation.email(f.getString("email"));
            if (!email.isEmpty()) {
                parEmail.computeIfAbsent(email, k -> new ArrayList<>()).add(f);
            }
            Object historiques = f.get("idsHistoriques");
            if (historiques instanceof List<?> liste) {
                liste.stream().filter(Objects::nonNull).forEach(h -> parHistorique.put(String.valueOf(h), f));
            }
        }
    }
}
