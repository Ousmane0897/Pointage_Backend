package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.entities.parametres.ElementListe;
import com.example.Pointage_Cleanic.repositories.parametres.ElementListeRepository;
import com.example.Pointage_Cleanic.services.parametres.CatalogueListes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Listes de choix du lot 1 (lot 1 / 1c, D7), ChangeUnit 0023. Seules les valeurs que le CDC
 * donne sont écrites ; les autres listes sont déclarées au catalogue et restent vides, à remplir
 * par la Direction dans « Seuils et listes ».
 * <ul>
 *   <li>modes de paiement : Wave, Orange Money, virement, espèces (CDC §5.7 « Paiement ») ;</li>
 *   <li>familles d'articles : les six familles du CDC §8.1, compte comptable à renseigner ;</li>
 *   <li>types de magasin : central, atelier de production, déporté sur site (Q5, CDC §8.1).</li>
 * </ul>
 * Date de début : {@link EcrivainParametresMigration#DEBUT_HISTORIQUE} (seule une migration
 * écrit une date passée). Rejouable : un code déjà présent dans sa liste n'est pas réécrit ; le
 * rapport n'est écrit que si quelque chose a été créé.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ListesChoixInitialesMigration {

    public static final String ID = "0023-listes-choix-initiales";

    static final Map<String, List<String[]>> INITIALES = new LinkedHashMap<>();

    static {
        INITIALES.put("entreprise.modesPaiement", List.of(
                new String[]{"WAVE", "Wave"},
                new String[]{"ORANGE_MONEY", "Orange Money"},
                new String[]{"VIREMENT", "Virement"},
                new String[]{"ESPECES", "Espèces"}));
        INITIALES.put("stock.famillesArticles", List.of(
                new String[]{"MATIERES_PREMIERES", "Matières premières"},
                new String[]{"EMBALLAGES", "Emballages"},
                new String[]{"PRODUITS_FINIS", "Produits finis"},
                new String[]{"CONSOMMABLES", "Consommables"},
                new String[]{"EPI_TENUES", "EPI et tenues"},
                new String[]{"MATERIEL", "Matériel"}));
        INITIALES.put("stock.typesMagasin", List.of(
                new String[]{"CENTRAL", "Magasin central"},
                new String[]{"ATELIER", "Atelier de production"},
                new String[]{"DEPORTE", "Stock déporté sur site"}));
    }

    private final ElementListeRepository repository;
    private final CatalogueListes catalogue;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public void executer() {
        Map<String, Integer> crees = new LinkedHashMap<>();
        INITIALES.forEach((liste, elements) -> {
            catalogue.definition(liste);
            int ordre = 0;
            for (String[] e : elements) {
                ordre += 10;
                if (repository.findByListeAndCode(liste, e[0]).isPresent()) {
                    continue;
                }
                repository.save(ElementListe.builder()
                        .liste(liste).code(e[0]).libelle(e[1]).ordre(ordre).actif(true)
                        .attributs(liste.equals("stock.famillesArticles")
                                ? new LinkedHashMap<>(Map.of("compteComptable", "")) : new LinkedHashMap<>())
                        .dateDebut(EcrivainParametresMigration.DEBUT_HISTORIQUE)
                        .creePar(EcrivainParametresMigration.AUTEUR).creeLe(LocalDateTime.now(clock))
                        .build());
                crees.merge(liste, 1, Integer::sum);
            }
        });
        if (crees.isEmpty()) {
            return;
        }
        mongoTemplate.insert(new Document("migrationId", ID)
                .append("le", Date.from(clock.instant()))
                .append("comptages", new Document(new LinkedHashMap<>(crees)))
                .append("rejets", List.of()), "migration_rapports");
        log.info("{} : éléments de listes de choix créés {}", ID, crees);
    }
}
