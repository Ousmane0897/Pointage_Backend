package com.example.Pointage_Cleanic.migrations.droits;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Jeu de comptes au <b>format d'avant 1g</b> ({@code login} + {@code utilisateur}), écrit en
 * documents bruts pour ne dépendre d'aucune entité : il sert à la fois à la capture des décisions
 * d'avant ({@code decisions-avant.json}) et à {@code MigrationDroitsIT}, qui rejoue la migration
 * sur les mêmes données.
 *
 * <p>Chaque compte a un dossier employé (même e-mail) et un subordonné direct, pour que les
 * décisions de périmètre des congés soient observables.
 */
public final class JeuComptesAvant {

    public static final String RESSOURCE = "/migration-1g/comptes-avant.json";

    public record CompteAvant(String id, String email, String role, boolean loginSeul, boolean actif,
                              JsonNode modules) {
        public String dossierId() {
            return "d" + id.substring(1);
        }

        public String subordonneId() {
            return "s" + id.substring(1);
        }
    }

    private JeuComptesAvant() {
    }

    public static List<CompteAvant> comptes() {
        try (InputStream in = JeuComptesAvant.class.getResourceAsStream(RESSOURCE)) {
            JsonNode racine = new ObjectMapper().readTree(in);
            List<CompteAvant> comptes = new ArrayList<>();
            for (JsonNode n : racine) {
                comptes.add(new CompteAvant(
                        n.get("id").asText(),
                        n.get("email").asText(),
                        n.get("role").asText(),
                        n.path("loginSeul").asBoolean(false),
                        n.path("actif").asBoolean(true),
                        n.hasNonNull("modules") ? n.get("modules") : null));
            }
            return comptes;
        } catch (IOException e) {
            throw new IllegalStateException(RESSOURCE, e);
        }
    }

    /** Vide puis écrit {@code login}, {@code utilisateur} et les dossiers du jeu. */
    public static void installer(MongoTemplate mongo) {
        mongo.dropCollection("login");
        mongo.dropCollection("utilisateur");
        for (CompteAvant c : comptes()) {
            mongo.getCollection("dossiers_employes").deleteMany(new Document("_id",
                    new Document("$in", List.of(c.dossierId(), c.subordonneId()))));
            mongo.getCollection("dossiers_employes").insertOne(new Document("_id", c.dossierId())
                    .append("email", c.email())
                    .append("nom", "Nom")
                    .append("prenom", c.email().substring(0, c.email().indexOf('@')))
                    .append("statut", "ACTIF"));
            mongo.getCollection("dossiers_employes").insertOne(new Document("_id", c.subordonneId())
                    .append("email", "sub." + c.email())
                    .append("nom", "Subordonne")
                    .append("prenom", "De")
                    .append("statut", "ACTIF")
                    .append("superieurHierarchiqueId", c.dossierId()));

            mongo.getCollection("login").insertOne(new Document("_id", new ObjectId(c.id()))
                    .append("email", c.email())
                    .append("password", "$2a$10$abcdefghijklmnopqrstuuJ0bLx1dTzW7pF0JmRrQb6oK0VtqVQ1i")
                    .append("mustChangePassword", false)
                    .append("role", c.role()));
            if (!c.loginSeul()) {
                Document u = new Document("_id", new ObjectId(c.id()))
                        .append("prenom", "Prenom")
                        .append("nom", "Nom")
                        .append("email", c.email())
                        .append("password", "$2a$10$abcdefghijklmnopqrstuuJ0bLx1dTzW7pF0JmRrQb6oK0VtqVQ1i")
                        .append("poste", "Poste")
                        .append("role", c.role())
                        .append("mustChangePassword", false)
                        .append("active", c.actif());
                if (c.modules() != null) {
                    u.append("modulesAutorises", Document.parse(c.modules().toString()));
                }
                mongo.getCollection("utilisateur").insertOne(u);
            }
        }
    }
}
