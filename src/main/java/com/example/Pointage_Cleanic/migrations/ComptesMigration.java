package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.security.droits.CatalogueDroits;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Comptes d'avant 1g vers la collection {@code comptes} (lot 1 / 1g, D9), ChangeUnit 0025,
 * <b>transactionnelle</b> : copie seulement ; le renommage des anciennes collections en
 * {@code archive_*} est fait par la ChangeUnit 0026, non transactionnelle (MongoDB interdit
 * {@code renameCollection} dans une transaction, décision C4).
 *
 * <ul>
 *   <li>source : {@code utilisateur} (identité, rôle, drapeaux, état) et {@code login} (mot de
 *       passe, rôle du super-admin), rapprochés par e-mail normalisé ; un compte garde l'id de son
 *       document {@code utilisateur} (sinon celui de {@code login}) : les identifiants déjà
 *       enregistrés ailleurs (destinataires d'escalade, auteurs) restent valables ;</li>
 *   <li>e-mail en double dans une même collection : rapport et <b>échec</b> (démarrage refusé),
 *       rien n'est fusionné en silence ;</li>
 *   <li>le super-admin de {@code login} est le compte de la Directrice Générale : profils
 *       DIRECTION + ADMIN, sans profil transitoire (décision du 01/12) ;</li>
 *   <li>les autres comptes : un profil {@code MIGRE-n} par combinaison distincte de droits
 *       ({@link ConversionDroitsAvant1g}), qui garde exactement leurs décisions d'accès ;</li>
 *   <li>fiche du Personnel : rattachée si un seul dossier porte le même e-mail, sinon le compte est
 *       marqué {@code aRelier} (rapprochement complet en 1d) ;</li>
 *   <li>mot de passe à changer à la première connexion pour <b>tous</b> les comptes migrés,
 *       Directrice comprise (décision du 10/12 ; comptage {@code motDePasseAChanger}) ;</li>
 *   <li>périmètre vide (tous les sites, C6) ; rapport dans {@code migration_rapports}.</li>
 * </ul>
 * Rejouable : un compte déjà présent (même id) n'est pas réécrit ; un profil MIGRE de même
 * signature est réutilisé.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ComptesMigration {

    public static final String ID = "0025-comptes";
    public static final String LOGIN = "login";
    public static final String UTILISATEUR = "utilisateur";
    static final String PREFIXE_MIGRE = "MIGRE-";

    private final MongoTemplate mongoTemplate;
    private final CatalogueDroits catalogue;
    private final Clock clock;

    public void executer() {
        // Pas de collectionExists : listCollections est interdit dans une transaction MongoDB ;
        // une collection absente se lit comme une collection vide.
        List<Document> logins = lire(LOGIN);
        List<Document> utilisateurs = lire(UTILISATEUR);
        if (logins.isEmpty() && utilisateurs.isEmpty()) {
            return;
        }

        List<Document> rejets = new ArrayList<>();
        Map<String, Document> loginParEmail = indexer(logins, LOGIN, rejets);
        Map<String, Document> utilisateurParEmail = indexer(utilisateurs, UTILISATEUR, rejets);
        if (!rejets.isEmpty()) {
            rapport(new Document("doublons", rejets.size()), List.of(), rejets, List.of());
            throw new IllegalStateException("Migration " + ID + " : " + rejets.size()
                    + " e-mail(s) en double. Détail dans migration_rapports, migrationId " + ID + ".");
        }

        Profil direction = profilObligatoire(Profil.DIRECTION);
        Profil admin = profilObligatoire(Profil.ADMIN);
        Map<String, Profil> migresParSignature = profilsMigresExistants();

        Map<String, Document> emails = new TreeMap<>();
        loginParEmail.forEach((e, d) -> emails.put(e, d));
        utilisateurParEmail.forEach((e, d) -> emails.putIfAbsent(e, d));

        int crees = 0;
        int directrice = 0;
        List<Document> aRelier = new ArrayList<>();
        List<Document> remarques = new ArrayList<>();
        for (String email : emails.keySet()) {
            Document l = loginParEmail.get(email);
            Document u = utilisateurParEmail.get(email);
            String id = idTexte(u != null ? u.get("_id") : l.get("_id"));
            if (mongoTemplate.exists(new Query(Criteria.where("_id").is(id)), Compte.class)) {
                continue;
            }
            boolean estDirectrice = l != null && "SUPERADMIN".equalsIgnoreCase(texte(l, "role"));
            List<String> profils;
            if (estDirectrice) {
                profils = List.of(direction.getId(), admin.getId());
                directrice++;
            } else {
                if (u == null) {
                    remarques.add(new Document("email", masquer(email)).append("remarque",
                            "compte présent seulement dans login (hors super-admin) : droits repris de son rôle ; "
                                    + "à vérifier (l'ancien code ne le notifiait pas comme validateur)"));
                }
                String role = u != null && texte(u, "role") != null ? texte(u, "role") : texte(l, "role");
                Document modules = u == null ? null : u.get("modulesAutorises", Document.class);
                ConversionDroitsAvant1g.Resultat r = ConversionDroitsAvant1g.convertir(role, modules, catalogue);
                r.remarques().forEach(m -> remarques.add(new Document("email", masquer(email)).append("remarque", m)));
                if (r.niveaux().isEmpty() && r.sensibles().isEmpty()) {
                    profils = List.of();
                } else {
                    Profil p = migresParSignature.computeIfAbsent(r.signature(),
                            s -> creerProfilMigre(r, migresParSignature.size() + 1));
                    profils = List.of(p.getId());
                }
            }

            String employeId = dossierUnique(email);
            Document source = u != null ? u : l;
            Compte compte = Compte.builder()
                    .id(id)
                    .employeId(employeId)
                    .type(TypeCompte.INTERNE)
                    .modeConnexion(ModeConnexion.MOT_DE_PASSE)
                    .identifiants(new Compte.Identifiants(email, null))
                    .prenom(texte(source, "prenom"))
                    .nom(texte(source, "nom"))
                    .poste(texte(source, "poste"))
                    .motDePasseHash(l != null && texte(l, "password") != null ? texte(l, "password") : texte(u, "password"))
                    .profilIds(new ArrayList<>(profils))
                    .perimetre(new Compte.Perimetre())
                    .doubleAuthentification(estDirectrice)
                    .actif(u == null || !Boolean.FALSE.equals(u.get("active")))
                    .motifDesactivation(u == null ? null : texte(u, "motifDesactivation"))
                    // Décision du 10/12 : tout compte migré, Directrice comprise, choisit un nouveau
                    // mot de passe à sa première connexion en V3 (quelle que soit l'ancienne valeur).
                    .mustChangePassword(true)
                    .aRelier(employeId == null)
                    .creeLe(clock.instant())
                    .build();
            mongoTemplate.insert(compte);
            crees++;
            if (employeId == null) {
                aRelier.add(new Document("compteId", id).append("email", masquer(email)));
            }
        }

        if (crees == 0) {
            return;
        }
        Document comptages = new Document("comptesCrees", crees)
                .append("directrice", directrice)
                .append("profilsMigres", migresParSignature.size())
                .append("aRelier", aRelier.size())
                .append("motDePasseAChanger", crees);
        rapport(comptages, aRelier, List.of(), remarques);
        log.info("{} : {} compte(s) créé(s) dont {} Directrice, {} profil(s) MIGRE, {} à relier",
                ID, crees, directrice, migresParSignature.size(), aRelier.size());
    }

    private List<Document> lire(String collection) {
        return mongoTemplate.find(new Query(), Document.class, collection);
    }

    private static Map<String, Document> indexer(List<Document> docs, String collection, List<Document> rejets) {
        Map<String, Document> m = new LinkedHashMap<>();
        Map<String, List<String>> ids = new LinkedHashMap<>();
        for (Document d : docs) {
            String email = Compte.normaliserEmail(texte(d, "email"));
            if (email == null || email.isBlank()) {
                rejets.add(new Document("motif", "EMAIL_ABSENT").append("collection", collection)
                        .append("id", idTexte(d.get("_id"))));
                continue;
            }
            ids.computeIfAbsent(email, k -> new ArrayList<>()).add(idTexte(d.get("_id")));
            m.put(email, d);
        }
        ids.forEach((email, liste) -> {
            if (liste.size() > 1) {
                rejets.add(new Document("motif", "EMAIL_EN_DOUBLE").append("collection", collection)
                        .append("email", masquer(email)).append("ids", liste));
            }
        });
        return m;
    }

    private Profil profilObligatoire(String code) {
        Profil p = mongoTemplate.findOne(new Query(Criteria.where("code").is(code)), Profil.class);
        if (p == null) {
            throw new IllegalStateException("Migration " + ID + " : profil " + code + " absent (ChangeUnit 0024)");
        }
        return p;
    }

    private Map<String, Profil> profilsMigresExistants() {
        Map<String, Profil> m = new LinkedHashMap<>();
        for (Profil p : mongoTemplate.find(new Query(Criteria.where("origine").is(Profil.ORIGINE_MIGRATION)), Profil.class)) {
            ConversionDroitsAvant1g.Resultat r = new ConversionDroitsAvant1g.Resultat(
                    new TreeMap<>(p.droitsParCle()), p.getDroitsSensibles(), List.of());
            m.put(r.signature(), p);
        }
        return m;
    }

    private Profil creerProfilMigre(ConversionDroitsAvant1g.Resultat r, int numero) {
        String code = PREFIXE_MIGRE + numero;
        while (mongoTemplate.exists(new Query(Criteria.where("code").is(code)), Profil.class)) {
            numero++;
            code = PREFIXE_MIGRE + numero;
        }
        Profil p = Profil.builder()
                .code(code)
                .libelle("Profil migré " + numero)
                .description("Créé par la migration " + ID + " : reproduit les droits d'avant 1g "
                        + "(rôle et drapeaux) des comptes qui le portent.")
                .nature(NatureProfil.METIER)
                .droits(Profil.versListe(r.niveaux()))
                .droitsSensibles(r.sensibles().isEmpty() ? EnumSet.noneOf(com.example.Pointage_Cleanic.Enum.comptes.DroitSensible.class)
                        : EnumSet.copyOf(r.sensibles()))
                .doubleAuthentification(false)
                .actif(true)
                .origine(Profil.ORIGINE_MIGRATION)
                .creeLe(clock.instant())
                .build();
        return mongoTemplate.insert(p);
    }

    private String dossierUnique(String email) {
        Query q = new Query(Criteria.where("email").regex("^" + Pattern.quote(email) + "$", "i"));
        q.fields().include("_id");
        List<Document> dossiers = mongoTemplate.find(q, Document.class, "dossiers_employes");
        return dossiers.size() == 1 ? idTexte(dossiers.get(0).get("_id")) : null;
    }

    private void rapport(Document comptages, List<Document> aRelier, List<Document> rejets, List<Document> remarques) {
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", comptages)
                .append("aRelier", aRelier)
                .append("remarques", remarques)
                .append("rejets", rejets), "migration_rapports");
    }

    static String idTexte(Object id) {
        return id instanceof ObjectId o ? o.toHexString() : String.valueOf(id);
    }

    static String texte(Document d, String champ) {
        if (d == null) {
            return null;
        }
        Object v = d.get(champ);
        return v == null ? null : v.toString();
    }

    /** {@code d*****@cleanic.sn} : les rapports ne donnent pas les adresses en clair. */
    static String masquer(String email) {
        if (email == null) {
            return null;
        }
        int a = email.indexOf('@');
        if (a <= 1) {
            return "***" + (a >= 0 ? email.substring(a) : "");
        }
        return email.charAt(0) + "*".repeat(Math.max(1, a - 1)) + email.substring(a).toLowerCase(Locale.ROOT);
    }
}
