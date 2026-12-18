package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.rapprochements.NatureRapprochement;
import com.example.Pointage_Cleanic.entities.commercial.Client;
import com.example.Pointage_Cleanic.entities.commercial.ContratClient;
import com.example.Pointage_Cleanic.migrations.RepriseTiers.Source;
import com.example.Pointage_Cleanic.migrations.rapprochement.DecisionsMigration;
import com.example.Pointage_Cleanic.migrations.rapprochement.RapportMigration;
import com.example.Pointage_Cleanic.services.tiers.CodesTiers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Reprise des clients (lot 1 / 1f, conception §3.4), ChangeUnit 0049, transactionnelle et
 * rejouable ({@link RepriseTiers}) :
 * <ul>
 *   <li>{@code sites_clients.raisonSociale} d'un site sans client → {@code clientId} ; l'ancien texte
 *       en {@code raisonSocialeOrigine}, la raison sociale devient celle de la fiche ;</li>
 *   <li>{@code stockv2_bons_sortie.destinataire.clientNom} (destinataire CLIENT) →
 *       {@code destinataire.clientId}, le nom reste en instantané ;</li>
 *   <li>{@code stockv2_chantiers.client} → {@code clientId}, le texte reste en instantané.</li>
 * </ul>
 * Fiches créées au statut {@code CLIENT} (aucun prospect dans les sources). Un site actif sans
 * client est compté ({@code sitesSansClient}) dans le rapport d'un passage qui a repris ou signalé
 * quelque chose ; un passage sans rien à reprendre n'écrit rien (base déjà migrée : un site sans
 * client y est permis tant que {@code terrain.site.clientObligatoire} vaut {@code false}, et le
 * contrôle du prestataire les compte). Son client se choisit à l'écran du site.
 * Cas {@code TIERS_PROCHE} (nature {@code CLIENT_TEXTE}) tranchés à l'écran du Commercial ou par
 * {@code 0049-clients-reprise.csv} (idSource = fiche, LIER vers la fiche gardée, ou IGNORER).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClientsRepriseMigration {

    public static final String ID = "0049-clients-reprise";

    public static final RepriseTiers.Config CONFIG = new RepriseTiers.Config(ID, Client.COLLECTION, CodesTiers.CLIENT,
            NatureRapprochement.CLIENT_TEXTE, new Document("statut", "CLIENT"), List.of(
            new Source("sites_clients", new Document(), List.of("raisonSociale"), "clientId",
                    "raisonSocialeOrigine", "raisonSociale", "sites"),
            new Source("stockv2_bons_sortie", new Document("destinataire.type", "CLIENT"),
                    List.of("destinataire.clientNom"), "destinataire.clientId", null, null, "bons_sortie"),
            new Source("stockv2_chantiers", new Document(), List.of("client"), "clientId", null, null, "chantiers")),
            Map.of(ContratClient.COLLECTION, "clientId"));

    private final MongoTemplate mongoTemplate;
    private final RepriseTiers reprise;
    private final RapportMigration rapport;
    private final DecisionsMigration decisions;

    public void executer() {
        executer(decisions.charger(ID));
    }

    /** Point d'entrée des tests : décisions fournies au lieu du fichier. */
    public void executer(Map<String, DecisionsMigration.Decision> fichier) {
        RapportMigration.Contenu c = new RapportMigration.Contenu();
        reprise.executer(CONFIG, fichier, c);
        if (c.comptages().isEmpty() && c.rejets().isEmpty()) {
            return; // rien repris ni en attente : base déjà migrée, aucune écriture (MigrationsIT)
        }
        long sansClient = mongoTemplate.getCollection("sites_clients").countDocuments(new Document("actif", true)
                .append("$or", List.of(new Document("clientId", new Document("$not", new Document("$type", "string"))),
                        new Document("clientId", ""))));
        if (sansClient > 0) {
            c.fixer("sitesSansClient", (int) sansClient);
        }
        rapport.ecrire(ID, c);
        log.info("{} : {} ; en attente {}", ID, RepriseTiers.trier(c.comptages()), c.parMotif());
    }

    /** Application d'une décision prise à l'écran : la migration rejouée la relit. */
    public void rejouer() {
        executer();
    }
}
