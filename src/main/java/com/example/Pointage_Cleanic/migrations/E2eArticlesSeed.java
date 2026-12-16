package com.example.Pointage_Cleanic.migrations;

import com.example.Pointage_Cleanic.Enum.comptes.DroitSensible;
import com.example.Pointage_Cleanic.Enum.comptes.ModeConnexion;
import com.example.Pointage_Cleanic.Enum.comptes.NatureProfil;
import com.example.Pointage_Cleanic.Enum.comptes.NiveauDroit;
import com.example.Pointage_Cleanic.Enum.comptes.TypeCompte;
import com.example.Pointage_Cleanic.Enum.stockv2.MethodeValorisation;
import com.example.Pointage_Cleanic.Enum.stockv2.NatureArticle;
import com.example.Pointage_Cleanic.Enum.stockv2.UniteStock;
import com.example.Pointage_Cleanic.entities.comptes.Compte;
import com.example.Pointage_Cleanic.entities.comptes.Profil;
import com.example.Pointage_Cleanic.entities.stockv2.ProduitStock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Essais de bout en bout de 1e (ChangeUnit {@code 9105}, profil {@code e2e}, base dont le nom contient
 * « e2e ») : de quoi exercer le référentiel article, les magasins, le matériel lié à un article et
 * le « Cas à trancher » du catalogue.
 *
 * <ul>
 *   <li>trois articles libres de toute extension : un MATERIEL (pour créer une unité), une matière
 *       première en KG et un consommable en L (pour la fiche matière première et le produit phyto) ;</li>
 *   <li>un article « Bidon 20 L vide » rangé en consommables : la 0040, rejouée, propose son
 *       reclassement en emballages ;</li>
 *   <li>deux unités « Monobrosse essai » sans article : la 0045, rejouée, propose leur regroupement
 *       (l'unité du jeu {@code 9104} forme un second groupe) ;</li>
 *   <li>un produit phyto sans article : la 0044, rejouée, lui crée un article en litres et ouvre le
 *       cas {@code UNITE_A_CONFIRMER}.</li>
 *   <li>un compte EXTERNE {@code articles@…} (SAISIE sur les matières premières chimie et le phyto
 *       Terrain), seul du jeu à créer une fiche matière première et un produit phyto depuis un article.</li>
 * </ul>
 * Les cas sont ouverts par les migrations elles-mêmes, comme au basculement. Magasins : ceux de la
 * {@code 0046} ({@code MAG-CENTRAL}, {@code MAG-ATELIER}) ; le site du jeu {@code 9103} sert au magasin déporté.
 */
@Slf4j
@Component
@Profile("e2e")
@RequiredArgsConstructor
public class E2eArticlesSeed {

    public static final String ARTICLE_MATERIEL = "e2e-article-materiel";
    public static final String ARTICLE_MP = "e2e-article-mp";
    public static final String ARTICLE_PHYTO = "e2e-article-phyto";
    public static final String ARTICLE_A_RECLASSER = "e2e-article-bidon";
    public static final String CODE_MATERIEL = "E2E-ART-MAT";
    public static final String CODE_MP = "E2E-ART-MP";
    public static final String CODE_PHYTO = "E2E-ART-PHY";
    public static final String HOMOLOGATION_REPRISE = "E2E-HOM-1";
    public static final String EMAIL_ARTICLES = "articles@e2e.pointic.test";
    public static final String PROFIL_ARTICLES = "E2E-ARTICLES-CHIMIE-PHYTO";

    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final ArticlesFamillesMigration familles;
    private final PhytoArticlesMigration phyto;
    private final MaterielArticlesMigration materiel;
    private final Clock clock;

    @Value("${E2E_STOCK_PASSWORD:}")
    private String motDePasseComptes;

    public void executer() {
        E2eGardeFou.verifierBase(mongoTemplate.getDb().getName());
        LocalDateTime maintenant = LocalDateTime.now(clock);

        article(ARTICLE_MATERIEL, CODE_MATERIEL, "Autolaveuse 50 L", "MATERIEL", NatureArticle.DURABLE, UniteStock.PIECE, maintenant);
        article(ARTICLE_MP, CODE_MP, "Tensioactif essai", "MATIERES_PREMIERES", NatureArticle.CONSOMMABLE, UniteStock.KG, maintenant);
        article(ARTICLE_PHYTO, CODE_PHYTO, "Désherbant essai", "CONSOMMABLES", NatureArticle.CONSOMMABLE, UniteStock.L, maintenant);
        article(ARTICLE_A_RECLASSER, "E2E-BIDON", "Bidon 20 L vide", "CONSOMMABLES", NatureArticle.CONSOMMABLE, UniteStock.PIECE, maintenant);

        for (String code : new String[]{"E2E-MONO-1", "E2E-MONO-2"}) {
            mongoTemplate.getCollection("terrain_materiel").insertOne(new Document("_id", "e2e-" + code.toLowerCase())
                    .append("code", code).append("nom", "Monobrosse essai").append("type", "MONOBROSSE")
                    .append("statut", "EN_SERVICE").append("createdAt", maintenant).append("updatedAt", maintenant));
        }
        mongoTemplate.getCollection("produits_phyto").insertOne(new Document("_id", "e2e-phyto-reprise")
                .append("nomCommercial", "Herbicide repris").append("numeroHomologation", HOMOLOGATION_REPRISE)
                .append("actif", true).append("createdAt", maintenant));

        compteArticles();

        familles.executer(Map.of());
        phyto.executer(Map.of());
        materiel.executer(Map.of());
        log.info("Profil e2e : jeu de départ 1e créé (articles, parc et produit phyto à reprendre).");
    }

    /** Compte EXTERNE (sans fiche) : matières premières chimie et produits phyto, en saisie. */
    private void compteArticles() {
        Map<String, NiveauDroit> droits = new LinkedHashMap<>();
        droits.put("productionChimie.matieresPremieres", NiveauDroit.SAISIE);
        droits.put("terrain.phytosanitaire", NiveauDroit.SAISIE);
        Profil profil = mongoTemplate.insert(Profil.builder()
                .code(PROFIL_ARTICLES).libelle("Essai : matières premières chimie et produits phyto")
                .nature(NatureProfil.METIER).droits(Profil.versListe(droits))
                .droitsSensibles(EnumSet.noneOf(DroitSensible.class))
                .actif(true).origine(Profil.ORIGINE_SAISIE).creeLe(clock.instant()).build());
        mongoTemplate.insert(Compte.builder()
                .type(TypeCompte.EXTERNE).modeConnexion(ModeConnexion.MOT_DE_PASSE)
                .identifiants(new Compte.Identifiants(EMAIL_ARTICLES, null))
                .prenom("Fatou").nom("Ba").poste("Prestataire catalogue")
                .dateExpiration(LocalDate.now(clock).plusYears(1))
                .motDePasseHash(passwordEncoder.encode(E2eGardeFou.exiger("E2E_STOCK_PASSWORD", motDePasseComptes)))
                .profilIds(new ArrayList<>(List.of(profil.getId())))
                .perimetre(new Compte.Perimetre()).actif(true).mustChangePassword(false).aRelier(false)
                .creeLe(clock.instant()).build());
    }

    private void article(String id, String code, String libelle, String famille, NatureArticle nature, UniteStock unite,
                         LocalDateTime maintenant) {
        mongoTemplate.insert(ProduitStock.builder().id(id).code(code).libelle(libelle).famille(famille).nature(nature)
                .dureeVieMois(nature == NatureArticle.DURABLE ? 60 : null).unite(unite).seuilAlerte(0)
                .prixUnitaire(1000).methodeValorisation(MethodeValorisation.FIXE).actif(true)
                .createdAt(maintenant).updatedAt(maintenant).build());
    }
}
