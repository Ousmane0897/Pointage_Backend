# Lot 1 — Sous-branche 1e : référentiel article unique

Branche `refonte/v3-1e-articles`, créée le 14/12/2026 dans les deux dépôts depuis `refonte/v3` à jour : backend `b3e13ab`, front `edfd5bf`. Elle met en œuvre la conception `docs/refonte/lot-1-conception.md` :
- D8 pour l'article, ses extensions et le magasin ;
- la migration §3.3 ;
- la section 1e.

Lignes F001 (article) et F023. Le plan a été validé le 14/12, avec les réponses et corrections du §1.

> **Point d'arrêt validé le 15/12**, avec deux ajustements (§8). Backend terminé : B1 à B9 commités, suite complète verte (§9). Écrans F1 à F7 commités (§10), avec les correctifs du 16/12. **Parcours e2e verts 3 fois d'affilée le 16/12 (57 passed chacun)**. Fusion dans `refonte/v3` et push décidés le 16/12.

## 0. Rappel de la conception (section 1e)

- **Objectif** : un seul catalogue d'articles, tenu par le Stock (CDC §3, §8.1 « Catalogue unique »), que les autres modules lisent par identifiant (D8, §3.3).
- **Lignes** : F001 (article), F023 (reprise contrôlée).
- **Dépendances** : 1d (sites), 1c (listes de choix).
- **Décisions citées** :
  - D8 : `articles` = `stockv2_produits` renommée, ids conservés ; extensions `articleId` (matières premières, produits phyto, `terrain_materiel` obligatoire) ; `magasins` ; instantanés seulement dans les pièces ;
  - D1 (`ExecuteurTransactionnel`), D2 et D3 (Mongock, `IndexesAttendus`), D4 (plus de suppression) ;
  - D6 (`AuditorAware`, prévu « en 1d/1e ») ;
  - D7 (listes de choix : famille, type de magasin) ;
  - D9 (droits, `@Sensible PRIX_ACHAT`) ;
  - Q5 (magasins), Q12 (six familles, parc rattaché à un article).
- **Critères d'acceptation** :
  1. migration §3.3 avec 0 cas non résolu sur des jeux construits dans les tests ; procédure du rapport à blanc écrite pour le prestataire ;
  2. `ReferentielArticleIT` : un article créé une fois est visible dans Stock, dans la fiche matière première (Chimie) et dans les produits phyto ;
  3. la formulation lit code, libellé et unité depuis l'article ;
  4. valeur du stock et soldes chimie inchangés (tests de comparaison) ;
  5. collection `produits` archivée, `ProduitService` supprimé ;
  6. les 6 familles du CDC §8.1 en liste de choix, chaque article actif dans une famille ;
  7. toute unité de `terrain_materiel` porte un `articleId` de famille matériel ; création d'une unité sans article refusée ;
  8. référentiel `magasins` avec `MAG-CENTRAL` et `MAG-ATELIER` ; magasin `DEPORTE` refusé sans `siteId`.

## 1. Décisions du 14/12

| Sujet | Décision |
|---|---|
| Q-e1 `typeProduit` | `famille` remplace `typeProduit` dans l'API, en entrée et en sortie. L'ancienne valeur est gardée en `typeProduitOrigine`. |
| Q-e2 Unité | L'enum `UniteStock` (10 valeurs) est la seule unité de l'article. Une matière première exige une unité compatible chimie (KG, G, L, ML, PIECE). Il n'y a pas de liste `stock.unites` : écart reporté dans la conception. |
| Q-e3 Articles créés par la reprise | **Phyto** : famille CONSOMMABLES ; code `PHY-` + numéro d'homologation normalisé, sinon `PHY-` + id. **Matériel** : code et libellé donnés par la décision ; par défaut `MAT-` + type. |
| Q-e4 Direction | Noté, non bloquant. La Direction valide les regroupements du parc et le reclassement vers les familles emballages ou matériel ; ces deux points se décident à l'écran « Cas à trancher » du catalogue. |
| E1 | Accepté avec une correction (voir §6). Le refus 422 `ARTICLE_REQUIS` ne porte que sur la **modification de la fiche** d'une unité de matériel (`PUT`). Les opérations courantes restent possibles sur une unité sans article : affecter, déclarer une panne, maintenance, maintenance programmée. Test : `MigrationMaterielArticlesIT`. |
| E2 à E9 | Acceptés (§6). |
| Règle ajoutée | Désactiver un article est refusé (409 `ARTICLE_UTILISE`) s'il a une quantité en stock non nulle, ou s'il est lié à une matière première, un produit phyto ou une unité de matériel actifs. Le message dit lequel. Test : `ReferentielArticleIT`. |
| Étapes | Un point d'arrêt après B8. B9 (jeu e2e, scripts du prestataire, annexe) vient après l'arrêt. |

## 2. Inventaire de l'existant

Chemins relatifs à `src/main/java/com/example/Pointage_Cleanic/` (back) et `src/app/` (front).

| Objet | Collection, classes | Routes | État |
|---|---|---|---|
| Article Stock v2 | `stockv2_produits` : `ProduitStock` (`typeProduit` 5 valeurs, `unite` `UniteStock`, `categorieId`, `fournisseurPrincipal` texte, `prixUnitaire`, `methodeValorisation`, `prixVente`, photo et fiche technique en `byte[]`, `@Version`), `ProduitStockService`, `ProduitStockMapper`, `ProduitDto` (`@Sensible` sur `prixUnitaire` et `prixVente`) | `/api/stock/produits` : CRUD multipart, `/bulk`, 2 PATCH, photo, fiche technique | **Partiel** : pas de famille, nature, durée de vie, stock de sécurité ni suivi par lot ; `DELETE` sans contrôle de référence ; `/bulk` par compensation |
| Catégories | `stockv2_categories` : `CategorieStock` (sans `actif`) | `/api/stock/categories` (+ DELETE) | **Partiel** : la suppression existe encore |
| Instantanés de l'article | `MouvementStock`, `LigneBon`, `LigneInventaire`, `SuppressionStockLog` (`produitCode`, `produitLibelle`, `unite`) | — | **Conforme** (écrits par le serveur) |
| Article legacy | `produits` : `Produit`, `ProduitRepository` + `Custom`/`Impl`, `ProduitService`, `Dto/ProduitDto` ; index `search_idx` | aucune | **Code mort** : aucun appelant hors `ProduitServiceTest` et `ProduitRepositoryTest` |
| Matière première | `production_chimie_matieres_premieres` : `MatierePremiere` (`code`, `nom`, `unite` `UniteChimie`, `fournisseur`, `quantiteEnStock`, MA %, FDS en `byte[]`), sans `@Version` | `/api/production-chimie/stock-chimie/matieres-premieres` (+ DELETE) | **Doublon** du catalogue |
| Copies chimie | `IngredientFormulation.matierePremiereNom` (**venu de la requête**) ; `ConsommationMp` (nom, unité) et `MouvementStockChimie` (code, nom, unité), écrits par le serveur | — | Ingrédient **non conforme** ; les autres sont des instantanés |
| Phyto | `produits_phyto` : `ProduitPhytosanitaire` (sans code ni unité ; entité exposée directement, sans DTO) ; `ApplicationPhyto` (instantané du nom et de l'homologation) | `/api/terrain/phytosanitaire/produits` (+ DELETE) | **Doublon** du catalogue |
| Parc matériel | `terrain_materiel` : `Materiel` (`code`, `nom`, `type` `TypeMateriel`, n° de série, `prixAcquisition` **non masqué**), sans `@Version` ; `MaintenanceProgrammee.materielNom` | `/api/terrain/materiel` (+ DELETE) | **Absent** : pas d'`articleId` |
| Formats de conditionnement | `production_chimie_formats_conditionnement` | DELETE en sursis « 1e » | Hors catalogue : un format relève de la gamme de l'Industrie (CDC §3). Seule la suppression est retirée |
| Listes de choix | `stock.famillesArticles` (6 valeurs, attribut `compteComptable`), `stock.typesMagasin` (CENTRAL, ATELIER, DEPORTE), seedées par la `0023` | `/api/listes-choix` | **Conforme** |
| Magasins | — | — | **Absent** |
| Référentiel article | modèle : `ReferentielEmployeLecture`, `ReferentielSitesController`, `DroitsExpr.REFERENTIEL_*` | — | **Absent** ; pas de droit `referentiels.articles` |
| Valeur du stock | `ValeurStockService.valeur` (quantité × `prixUnitaire`), `AnalyseFinanciereIT` | `/api/stock/valorisation/valeur-stock` | Référence de comparaison |
| Garde-fous | `RoutesSuppressionIT` : 6 routes DELETE en sursis « 1e » ; `SuppressionsInterditesArchTest` : 5 services en sursis « 1e » | — | À vider |
| Front | Catalogue Stock (`adminPage/stock-v2/.../catalogue-produits/*`, `selecteur-produit` écrit à la main) ; matière première (code, nom, unité saisis) ; formulation (`<select>` de matières, unité choisie à part, `matierePremiereNom` envoyé) ; phyto (formulaire en ligne) ; matériel (`formulaire-materiel`) | Stock, chimie et phyto absents du client généré (`includeTags`) | Peu de `data-testid` hors Stock ; aucun parcours e2e pour la chimie ni le phyto |

**Unités.** Elles sont représentées de trois façons :
- Stock : 10 valeurs (`UniteStock`) ;
- chimie : 5 valeurs (`UniteChimie`), un sous-ensemble des précédentes ;
- phyto et `ProduitUtilise` des interventions : texte libre.

**Numéros libres** :
- ChangeUnits à partir de `0039` ;
- index `0114` ;
- jeu e2e `9105`.

## 3. Données à migrer et cas ambigus

Mêmes règles qu'en 1d :
- aucun rattachement deviné ;
- un cas non tranché va dans `rapprochements` et dans un fichier `migrations/decisions/<id>.csv`, relu à chaque passage ;
- les migrations sont rejouables sans effet ;
- les rapports ne contiennent que des identifiants et des comptages, avec des clés sans point.

| ChangeUnit | Source → cible | Règle sûre | Cas en attente (motif) |
|---|---|---|---|
| `0039-articles-renommage` (non transactionnelle) | `stockv2_produits` → `articles` | Renommage, ids et index conservés ; rejouable | — |
| `0040-articles-familles` | `typeProduit` → `famille` | MATIERE_PREMIERE → MATIERES_PREMIERES, PRODUIT_FINI → PRODUITS_FINIS, CONSOMMABLE → CONSOMMABLES, EPI → EPI_TENUES, MATERIEL → MATERIEL (la valeur existe déjà dans le code). Nature : DURABLE pour MATERIEL, CONSOMMABLE sinon. `typeProduitOrigine` gardé. Catégories : `actif = true` | `RECLASSEMENT_PROPOSE` (non bloquant), `TYPE_INCONNU` |
| `0041-articles-legacy` | `produits` → `articles.idsHistoriques` | Code normalisé, sinon libellé normalisé, avec un seul candidat | `ARTICLE_LEGACY_ORPHELIN` (CREER un article inactif, ou IGNORER), `ARTICLE_LEGACY_AMBIGU` |
| `0042-archivage-produits-legacy` (non transactionnelle) | `produits` → `archive_produits` | — | — |
| `0043-matieres-premieres-articles` | matière première → `articleId` | Code, puis libellé, avec un seul article et la même unité : lien. Aucun article : création (famille MATIERES_PREMIERES). `code`, `nom` et `unite` passent en `*Origine` ; `quantiteEnStock` reste intacte | `UNITE_DIVERGENTE`, `CONFLIT_CODE`, `ARTICLE_AMBIGU` |
| `0044-phyto-articles` | produit phyto → `articleId` | `nomCommercial` = libellé, avec un seul candidat : lien. Sinon création (Q-e3) | `CONFLIT_CODE`, `ARTICLE_AMBIGU` |
| `0045-materiel-articles` | `terrain_materiel` → `articleId` | Aucun rattachement automatique. Regroupement proposé par type + nom normalisés ; `articleId` posé sur décision seulement (CREER pour le groupe, ou LIER à un article MATERIEL) | `MATERIEL_A_REGROUPER` (un cas par groupe) |
| `0046-magasins-depart` | — → `magasins` | `MAG-CENTRAL`, `MAG-ATELIER` | — |
| `0047-profils-referentiel-articles` | `profils` | `referentiels.articles` en LECTURE pour les profils de départ qui lisent les référentiels | — |
| `0114-index-articles` | index | `articles` (famille, actif), `idsHistoriques` ; `articleId` de la matière première, du phyto et du matériel ; `magasins` (code unique, siteId). Suppression de `MatierePremiere.code_unique` et `Produit.search_idx` | — |
| `9105-e2e-articles` | profil `e2e` | Jeu de départ des parcours (B9) | — |

**Ordre des ChangeUnits.** Le basculement joue toutes les ChangeUnits à la suite. Celles qui passent avant la `0039` et touchent les produits ne citent que le nom littéral `stockv2_produits` : c'est le cas de la `0011` (version initiale). Elles s'appliquent donc à la collection d'origine, avant son renommage. Les index de la `0103` sont créés après la `0039`, directement sur `articles`. Le script `detecter-doublons.js`, joué sur l'ancienne base, lit `stockv2_produits` tant que `articles` n'existe pas.

**Contrôles avant et après, sur les jeux de test** :
- `ValeurStockService` donne la même valeur, au total et par site ;
- la somme des `quantiteEnStock` chimie est inchangée ;
- source = liés + créés + en attente.

## 4. Écarts avec la conception (acceptés le 14/12)

1. **Cas non tranchés.** Comme en 1d, ils vont dans `rapprochements` ; le démarrage n'est pas refusé. Pour le matériel, §3.3.5 disait « une unité sans décision fait échouer la migration ». À la place :
   - une unité ancienne sans article reste utilisable (affecter, panne, maintenance, maintenance programmée) ;
   - seule la modification de sa fiche (`PUT`) est refusée, en 422 `ARTICLE_REQUIS` ;
   - la création sans article est refusée (400) ;
   - le contrôle du prestataire donne le nombre de groupes en attente.
2. **Noms gardés.** La classe `ProduitStock` et les routes `/api/stock/produits` gardent leur nom ; seule la collection devient `articles`. Renommage de la classe au lot 3.
3. **Nature.** C'est un enum (CONSOMMABLE / DURABLE) et non une liste de choix : la durée de vie est obligatoire si l'article est DURABLE.
4. **Droits.** Les décisions de reprise demandent VALIDATION sur `stock.catalogue`. Les magasins sont sous `stock.catalogue`. Nouveau droit `referentiels.articles` (LECTURE).
5. **Plus de suppression.** Elle disparaît pour les produits, catégories, matières premières, formats, produits phyto et matériel (désactivation motivée et réactivation à la place). La suppression des applications phyto reste au lot 2. Le `/bulk` passe en transaction.
6. **Matière première.** Elle ne stocke plus code, nom ni unité (gardés en `*Origine`) ; son index `code_unique` est supprimé. Une matière première ou un produit phyto est lié à un article actif, au plus un par article.
7. **Formulation.** `matierePremiereNom` envoyé par le client est ignoré. Code, libellé et unité de l'article sont résolus à la lecture, en lot. L'`unite` de l'ingrédient reste l'unité du dosage. Les versions passées gardent leur copie.
8. **Masquage et auteurs.** `Materiel.prixAcquisition` passe sous `@Sensible(PRIX_ACHAT)`. `AuditorAware` est posé sur `articles` et `magasins`.
9. **Fournisseur et valorisation.** Le fournisseur reste en texte jusqu'à 1f ; `methodeValorisation` garde ses 3 valeurs.
10. **Niveau de la désactivation** (constaté en B1, à valider). Pour les articles et les catégories, désactiver et réactiver demandent **TOUT** sur `stock.catalogue`, comme l'ancien `DELETE`, et non SAISIE comme pour les sites. Avec SAISIE, le magasinier aurait obtenu un droit qu'il n'avait pas, et `MigrationDroitsIT` (chaque compte garde ses décisions) l'a relevé. Les deux routes sont déclarées comme remplaçantes dans ce test.
11. **Unité** (Q-e2). L'enum `UniteStock` sert d'unité ; il n'y a pas de liste `stock.unites`.
12. **E-mail d'une fiche du Personnel facultatif** (règle tranchée le 16/12, hors périmètre articles, relevé par l'e2e). L'écran de la fiche (étape Contacts) et l'import Excel l'exigeaient, le serveur non : une fiche sans e-mail ne se modifiait à l'écran qu'en inventant une adresse. Il est désormais facultatif partout, format contrôlé quand il est rempli (colonne `Email` du modèle Excel, l'ancien en-tête `Email *` reste lu). Il reste obligatoire pour créer un compte INTERNE : le serveur répondait déjà 400 sans adresse dans la fiche ni dans la requête, ce que `ProfilsDirectionAdminIT` vérifie maintenant. Specs Jest : `formulaire-employe.component.spec.ts`, `import-employe-excel.service.spec.ts`.

## 5. Backend : ce qui a été fait (B1 à B8)

| Étape | Commit | Contenu |
|---|---|---|
| B1 | `1167ae6` | `stockv2_produits` renommée `articles` (`0039`) ; `famille` remplace `typeProduit` ; nature, durée de vie, stock de sécurité, suivi par lot, `idsHistoriques`, auteurs (`AuditorAware`) ; `0040` (familles) ; désactivation motivée des articles et catégories ; 409 `ARTICLE_UTILISE` ; `/bulk` en transaction |
| B2 | `7424a53` | `/api/referentiels/articles` ; `ReferentielArticleLecture` (`charger`, `articles(ids)` en une requête) ; droit `referentiels.articles` ; `0047` |
| B3 | `e72b76b` | `0041` (ancien catalogue `produits` → `idsHistoriques`), `0042` (archivage) ; `Produit*` et `ProduitService` supprimés |
| B4 | `a2a0ed4` | Matière première liée à l'article (`0043`) ; formulation lue dans l'article ; désactivation des matières premières et des formats de conditionnement |
| B5 | `11476b2` | Produit phyto lié à l'article (`0044`), `ProduitPhytoDto` ; désactivation |
| B6 | `1762e73` | Unité de matériel liée à un article MATERIEL (`0045`) ; `prixAcquisition` sous `@Sensible(PRIX_ACHAT)` ; mise hors service motivée |
| B7 | `f4de83b` | Magasins (`0046`) : `/api/stock/magasins`, `/api/referentiels/magasins` |
| B8 | `7cca3c1` | « Cas à trancher » du catalogue (`/api/stock/catalogue/rapprochements`) ; index `0114` |
| Ajustements | `836b7d1` | Cas `UNITE_A_CONFIRMER` pour les articles créés par la reprise phyto ; matériel désactivé = `REFORME` (§8) |
| B9 | (ce commit) | Jeu e2e `9105` ; scripts `rapport-a-blanc-1e.js` et `controles-apres-1e.js` (`RapportABlanc1eScriptIT`) ; annexe 1e de `basculement-v3.md` ; `operationId` et tags sur les contrôleurs touchés ; `CLAUDE.md` ; écarts reportés dans la conception |

**B8 en détail.**
- Natures servies : `ARTICLE_FAMILLE` (type inconnu et reclassement proposé), `ARTICLE_LEGACY`, `ARTICLE_MP`, `ARTICLE_PHYTO`, `ARTICLE_MATERIEL`. Le reclassement n'a pas de nature à lui : c'est le motif `RECLASSEMENT_PROPOSE` de `ARTICLE_FAMILLE`.
- Comme en 1d, la décision est enregistrée sur le cas puis appliquée **en rejouant la migration**, qui relit la décision de l'écran : une seule règle d'application, la même que pour le fichier de décisions. Seul le reclassement passe par `ArticlesFamillesMigration.appliquerReclassement` (même écriture que le fichier).
- Actions permises : famille `LIER` (famille de la liste), reclassement `LIER` ou `IGNORER` ; ancien catalogue `LIER`, `CREER`, `IGNORER` ; matière première et phyto `LIER` ou `CREER` (l'article choisi doit être de la bonne famille, d'unité chimie pour une matière première, et sans autre extension) ; parc `LIER` à un article MATERIEL ou `CREER` (`cibleId` facultatif = code de l'article créé). Sinon 400.
- Cas déjà tranché : 409 ; version du cas changée : 409 `CONFLIT_VERSION`. Transaction (`ExecuteurTransactionnel`) et journal d'audit.
- **Règle 3** (un module n'appelle pas le service d'écriture d'un autre) : les familles admises (chimie, phyto, matériel) et l'unité chimie d'un article sont rangées dans `ReferentielArticleLecture`, que tous les modules lisent ; `MatierePremiereService`, `PhytosanitaireService` et `MaterielService` y renvoient. Le panneau du Stock ne dépend donc d'aucun service Chimie ou Terrain (`SuppressionsInterditesArchTest` l'avait relevé).
- **Défaut corrigé en passant** : la `0040` levait une `NullPointerException` quand la famille d'un article venait de l'écran (elle cherchait la décision dans le fichier). Le chemin de l'écran n'avait jamais été exercé ; il l'est par `RapprochementArticlesIT`.

## 6. Migrations : rapports sur les jeux de test

Tous les jeux sont construits dans les tests (Testcontainers) ; aucun ne dépend du serveur. Chaque migration est rejouée sans effet dans son test.

| ChangeUnit | Test | Ce qui est vérifié |
|---|---|---|
| `0039`, `0040` | `MigrationArticlesIT` (B1) | renommage, ids conservés ; famille posée depuis le type ; `TYPE_INCONNU` et `RECLASSEMENT_PROPOSE` en attente ; décisions du fichier ; valeur du stock inchangée |
| `0041`, `0042` | `MigrationArticlesLegacyIT` | lien par code puis libellé ; orphelin et ambigu en attente ; `CREER` donne un article inactif ; relit l'archive après la `0042` ; source = liés + créés + en attente |
| `0043` | `MigrationMatieresPremieresArticlesIT` | lien, création, `UNITE_DIVERGENTE`, `CONFLIT_CODE`, `ARTICLE_AMBIGU` ; somme des `quantiteEnStock` inchangée ; `code_unique` supprimé |
| `0044` | `MigrationPhytoArticlesIT` | lien par nom, création (`PHY-` + homologation), `CONFLIT_CODE`, `ARTICLE_AMBIGU` |
| `0045` | `MigrationMaterielArticlesIT` | rien d'automatique ; un cas par groupe (type + nom normalisés) ; `CREER` (`MAT-` + type, suffixé s'il est pris) et `LIER` ; `IGNORER` refusé |
| `0046` | `MagasinsIT` | `MAG-CENTRAL` et `MAG-ATELIER` créés une fois |
| `0047` | `ReferentielArticleLectureIT` (B2) | droit porté sans baisser un niveau |
| `0114` | `IndexesAttendusIT` (120 index), `DetecterDoublonsScriptTest` | 7 index : `articles` (`famille_actif`, `idsHistoriques`), `articleId_unique` de la matière première et du phyto (filtre partiel `$type: "string"`), `articleId` du matériel (simple : plusieurs unités par article), `magasins` (`code_unique`, `siteId`). Les 3 uniques sont ajoutés à `detecter-doublons.js` |

**Scripts du prestataire (B9).** `ops/mongo/rapport-a-blanc-1e.js` rejoue en mémoire, dans l'ordre du basculement et sans rien écrire, les règles de `0039` à `0046` : un article créé par la `0043` est vu par la `0044`, comme au basculement. Il sort des comptages et des motifs, et deux références (`valeurStock` en FCFA, `soldeChimieMilliemes`). `ops/mongo/controles-apres-1e.js` vérifie l'état d'après : 5 lignes à 0, 11 lignes égales au rapport à blanc. `RapportABlanc1eScriptIT` joue les deux scripts par `mongosh` sur un jeu construit, joue les migrations entre les deux, et compare ligne par ligne au rapport de chaque migration ; le jeu exerce chaque règle (y compris le conflit créé par un article que la `0043` vient de créer). Sorties : `build/rapports-1e/`.

## 7. Contrats d'API modifiés (à annoncer au front)

- **Articles** (`/api/stock/produits`) : `famille` remplace `typeProduit` en entrée et en sortie ; nouveaux champs `nature`, `dureeVieMois`, `stockSecurite`, `suiviParLot`. `DELETE` supprimé : `POST /{id}/desactiver {motif}` et `/reactiver` (TOUT sur `stock.catalogue`) ; 409 `ARTICLE_UTILISE`. Idem pour les catégories.
- **Référentiels** : `GET /api/referentiels/articles` (`q`, `famille` multiple, `actif`, page ≤ 200) et `/{id}` ; `GET /api/referentiels/magasins` et `/{id}`.
- **Matière première** : `articleId` obligatoire à la création ; `code`, `nom`, `unite` en lecture seule (lus dans l'article) ; `DELETE` → `/desactiver`, `/reactiver`. Formats de conditionnement : même remplacement.
- **Formulation** : `matierePremiereNom` envoyé est ignoré ; chaque ingrédient porte en lecture `articleId`, `articleCode`, `articleLibelle`, `articleUnite`.
- **Produit phyto** : `ProduitPhytoDto` (avec `articleId`, `articleCode`, `nomCommercial` lu dans l'article) au lieu de l'entité ; `DELETE` → `/desactiver`, `/reactiver`.
- **Matériel** : `articleId` obligatoire à la création (400) ; `PUT` d'une unité sans article → 422 `ARTICLE_REQUIS` ; `prixAcquisition` masqué sans `PRIX_ACHAT` (et 403 `CHAMP_SENSIBLE` s'il est envoyé) ; `DELETE` → `/desactiver {motif}` (réforme : statut `REFORME`, retrait du parc, ajustement du 15/12), `/reactiver` (retour au parc, `EN_SERVICE`) ; une unité réformée n'est listée que sur `statut=REFORME`.
- **Magasins** : `/api/stock/magasins` (liste `actif`, `type` ; lecture ; création 201 ; modification ; `/desactiver`, `/reactiver`), LECTURE / SAISIE sur `stock.catalogue` ; 400 si `DEPORTE` sans site ou site sur un autre type ; 409 code en double.
- **Cas à trancher du catalogue** : `GET /api/stock/catalogue/rapprochements` (`statut`, `nature`), `GET /{id}`, `POST /{id}/decider {action, cibleId, motif, version}` (VALIDATION sur `stock.catalogue`).
- Codes : 409 `ARTICLE_UTILISE`, 422 `ARTICLE_REQUIS`.

## 8. Les deux corrections du 14/12 : confirmées

1. **Désactiver un article** est refusé en 409 `ARTICLE_UTILISE` si l'article a une quantité en stock non nulle, ou s'il est lié à une matière première active, un produit phyto actif ou une unité de matériel en service. Le message dit lequel :
   - « une quantité en stock de … » (B1) ;
   - « une matière première active de la Chimie » (B4) ;
   - « un produit phytosanitaire actif du Terrain » (B5) ;
   - « N unité(s) de matériel en service du Terrain » (B6 ; une unité hors service ne bloque pas).

   Contrôle centralisé dans `LiensArticle.liensActifs`, appelé par `ProduitStockService.desactiver`. Un cas par lien dans `ReferentielArticleIT`, chacun ajouté avec son étape (un nouveau commit à chaque fois, B1 n'a pas été réécrit).
2. **422 `ARTICLE_REQUIS`** ne porte que sur la modification de la fiche d'une unité de matériel (`PUT`) sans article. Affecter, déclarer une panne, maintenance et maintenance programmée restent possibles sur une unité sans article. Test : `MigrationMaterielArticlesIT.unite_sans_article_utilisable_mais_fiche_non_modifiable`, qui fait les quatre opérations puis le `PUT` refusé, puis le `PUT` accepté une fois un article MATERIEL fourni.

**Points tranchés au point d'arrêt (15/12)** :
- produit phyto : famille CONSOMMABLES seulement (accepté). L'unité L par défaut est acceptée, **avec un ajustement** : chaque article créé par la reprise phyto ouvre un cas **non bloquant** `UNITE_A_CONFIRMER` dans « Cas à trancher », rangé sous l'article (nature `ARTICLE_PHYTO`, collection `articles`, le produit phyto en candidat). La décision `CONFIRMER` (`cibleId` = unité) confirme ou corrige l'unité ; la correction est refusée (409) dès que l'article a un mouvement de stock, qui a copié l'unité. Test : `MigrationPhytoArticlesIT.unite_par_defaut_a_confirmer_ou_corriger` ;
- matériel, **ajustement** : désactiver une unité ne la met plus `HORS_SERVICE` (qui signifie en panne) mais **`REFORME`** (nouvelle valeur, retrait du parc), avec les événements `REFORME` et `RETOUR_AU_PARC`. Une unité réformée est exclue de la liste par défaut (visible avec `statut=REFORME`), des alertes de maintenance, de l'affectation, de la panne et de la maintenance (409) ; un `PUT` ne la fait pas sortir de la réforme (seul `/reactiver`), et ne peut pas l'y mettre (400). Une unité en panne bloque toujours la désactivation de son article, une unité réformée non. Il n'existait côté serveur aucun calcul de disponibilité du parc : l'exclusion porte sur ces lectures. Tests : `MigrationMaterielArticlesIT.unite_reformee_hors_de_la_liste_des_alertes_et_des_operations`, `ReferentielArticleIT` ;
- matière première, phyto et parc : `IGNORER` refusé (accepté) ;
- l'index `code_unique` de la matière première est supprimé dans la `0043` (accepté) ;
- les mouvements de solde chimie (`$inc`) incrémentent aussi `version` de la matière première ;
- magasins : le code ne change pas après création ; la liste des types est lue à la date du jour.

## 9. Ce qui reste, commits et suite complète

**Ce qui reste.**
- `ProduitUtilise` des fiches d'intervention (texte libre, sans id) : lot 2.
- Solde chimie `MatierePremiere.quantiteEnStock` : dette nommée de D8 (lot 3 ou 8).
- Bascule des soldes sur `magasinId` et bons de transfert : lot 3.
- Q-e4 (Direction) : la validation des regroupements du parc et des reclassements se fait à l'écran (VALIDATION sur `stock.catalogue`, que porte le profil DIRECTION).

**Suite complète** (`./gradlew test`, une à la fois) :

| Étape | Tests | Échecs |
|---|---|---|
| B1 | 1 254 | 0 |
| B2 | 1 260 | 0 |
| B3 | 1 250 | 0 (tests de `ProduitService` supprimés) |
| B4 | 1 259 | 2 corrigés avant le commit (`DroitsModulesSecuriteIT`, routes remplacées) |
| B5 | 1 263 | 0 |
| B6 | 1 267 | 0 |
| B7 | 1 270 | 1 sans rapport (`DetecterDoublonsScriptTest`, lu pendant l'écriture des index de B8) |
| B8 | 1 276 | 0 (un échec au premier passage, règle 3, corrigé avant le commit) |
| Ajustements | 1 278 | 0 |
| B9 | 1 279 | 0 |
| F7 (compte `articles@` du jeu 9105) | 1 279 | 0 (lancée par l'utilisateur ; assertions ajoutées dans `E2eSeedIT`, aucun test nouveau) |
| Correctifs du 16/12 (e-mail de `E2E-A02`, compte INTERNE sans e-mail) | 1 287 | 0 (203 classes, 0 ignoré ; lancée par l'utilisateur, après la fusion des correctifs e2e de 1d-2) |

## 10. Phase F : écrans (front)

### 10.1 Étapes

| Étape | Commit (front) | Contenu |
|---|---|---|
| F1 | `26857ba` | Client généré : tag `stock` ajouté à `ng-openapi-gen.json` (avec `production-chimie`, `terrain`, `referentiels`, `rapprochements`) ; `openapi/pointic-api.json` régénéré depuis le contrat de B9 (operationId et tags posés en B9 sur les contrôleurs touchés). |
| F2 | `0b6e378` | Catalogue du Stock : `typeProduit` remplacé par `famille` partout (modèles, filtres `famille`, export, import Excel avec colonne « Famille » qui accepte aussi les anciens types) ; familles lues dans la liste `stock.famillesArticles` (`FamillesArticlesService`, repli sur les 6 familles du CDC) ; formulaire produit : famille, nature (DURABLE d'office pour le matériel), durée de vie exigée si DURABLE, stock de sécurité, suivi par lot ; liste : filtre et badge de famille ; fiche : famille, nature, motif de désactivation. **Désactiver / Réactiver** (articles, catégories) à la place de Supprimer. Composants communs : `app-selecteur-article` (référentiel `/api/referentiels/articles`, familles admises en entrée) et la boîte `desactivation-dialog` (motif ≥ 10, message du serveur en cas de refus). |
| F3 | `71c10da` | Chimie : la fiche matière première se crée depuis un article (familles MP et emballages) ; code, nom et unité affichés, jamais envoyés ; formulation : code, libellé et unité de l'article pour chaque ingrédient (le nom n'est plus envoyé) ; matières premières et formats : Désactiver / Réactiver. |
| F4 | `3182b34` | Terrain : produit phyto créé depuis un article consommable (nom commercial = libellé, ni lui ni l'état envoyés) ; unité de matériel : article MATERIEL obligatoire, unité reprise sans article signalée ; statut **`REFORME`** (« Réformé, retiré du parc ») distinct de « Hors service » ; « Réformer » (motif) et « Remettre au parc » ; filtre « Réformé » ; ni affectation ni panne proposées sur une unité réformée ; événements « Réforme » et « Retour au parc » dans l'historique. |
| F5, F6 | `0ae6444` | Stock › **Magasins** (liste, création, modification sans changer le code, déporté ⇔ site client, désactivation motivée, réactivation) et Stock › **Cas à trancher du catalogue** (5 natures ; actions alignées sur le serveur ; cible famille, unité ou article ; motif ≥ 10 ; version envoyée). Routes, garde (`stock.catalogue`), entrées du menu. |
| F7 | `6afb653` | Parcours e2e (§10.3), compte `articles@` ajouté au jeu `9105` (backend), `docs/tests/e2e.md`. |

### 10.2 Corrections faites pendant la phase F

- **Lint strict des fichiers touchés** : les fichiers modifiés par 1e (202 depuis `refonte/v3`) passent `npm run lint:modifies` ; problèmes anciens corrigés au passage (labels reliés à leurs champs, `!=` → `!==`, `any` typés, signature d'index, fonction vide, espace insécable).
- **Labels englobants** : le script de liaison des labels avait donné un `for` à des labels qui contenaient déjà leur champ (formulation, matière première) ; corrigé avant le commit de F3.
- **jsdom** : `Blob.text()` absent sous Jest, lecture par `FileReader` dans le test de l'export.

- **16/12, parcours instable** `referentiel-article.spec.ts` (« un article encore en stock ne se désactive pas ») : clic « Désactiver » perdu pendant le rechargement de la liste après la recherche (squelette `@if (loading)`), fenêtre jamais ouverte, délai de 60 s. `desactiverAvecMotif` reclique jusqu'à l'ouverture, relit le motif et attend la confirmation active (aussi pour magasins et matériel) ; la recherche est attendue avant le clic. Vérifié : parcours seul `--repeat-each=10` 10 passed ; les 3 fichiers concernés 9 passed. Front `refonte/v3-1e-articles`.

### 10.3 Parcours e2e

| Fichier | Vérifie |
|---|---|
| `referentiel-article.spec.ts` | Stock : article MATERIEL créé durable (durée de vie exigée), retrouvé par le filtre de famille, désactivé (motif) puis réactivé, aucun « Supprimer » ; `E2E-SORTIE` en stock refusé (409 `ARTICLE_UTILISE`, message affiché). Compte `articles@` : fiche matière première et produit phyto créés depuis un article (code et nom non envoyés, recopiés par le serveur) |
| `magasins.spec.ts` | départ `MAG-CENTRAL` / `MAG-ATELIER` ; stock déporté impossible à enregistrer sans site, puis créé ; code en double refusé (409, message) ; désactivation motivée, visible avec « magasins désactivés », réactivation |
| `materiel-article.spec.ts` | unité refusée sans article, puis créée depuis `E2E-ART-MAT` ; réformée (motif) : hors de la liste par défaut, retrouvée par le filtre « Réformé », remise au parc ; unité reprise sans article (`E2E-MAT-1`) signalée à la modification |
| `cas-a-trancher-articles.spec.ts` | reclassement du bidon appliqué (famille Emballages au catalogue) ; unité du phyto repris corrigée en KG (IGNORER absent), listée dans « Traités » ; groupe « Monobrosse essai » : article créé (IGNORER absent) |

**Ajout au jeu e2e (backend)** : compte EXTERNE `articles@e2e.pointic.test` (date de fin dans un an, profil `E2E-ARTICLES-CHIMIE-PHYTO` : SAISIE sur `productionChimie.matieresPremieres` et `terrain.phytosanitaire`), créé par `E2eArticlesSeed` : aucun compte d'essai ne pouvait créer une matière première ni un produit phyto. `E2eSeedIT` le vérifie.

### 10.4 Contrats d'API

Aucun changement de contrat pendant la phase F : le front consomme ceux du §7 par le client généré (`StockService`, `ProductionChimieService`, `TerrainService`, `ReferentielsService`, `RapprochementsService`). Les anciens services écrits à la main gardent leurs lectures ; leurs méthodes de suppression sont retirées (`supprimer` des articles, catégories, matières premières, formats, produits phyto, matériel).

### 10.5 Écarts avec le plan

- **Un seul commit pour F5 et F6** : les lignes de route, de garde et de menu des deux écrans se suivent ; séparées, F5 n'aurait pas compilé seule.
- **Compte d'essai ajouté** (§10.3) : non prévu au plan, nécessaire aux parcours matière première et phyto.
- **Écran « Cas à trancher »** : la cible d'une décision appliquée est affichée par son identifiant (famille, unité ou id d'article) dans « Traités », sans relecture du libellé.

### 10.6 Mesures

| Mesure | Résultat (16/12/2026) |
|---|---|
| `npm run e2e` (front, backend profil e2e) | **3 passages d'affilée, 57 passed chacun** (57 parcours dans 27 fichiers, après fusion des correctifs e2e de 1d-2 ; back `040c9a7`, front `262cefe`), lancés par l'utilisateur |
| `npm run test:ci` (Jest) | **67 suites, 468 tests, 0 échec** (430 avant 1e ; 456 le 15/12) |
| `ng build` | vert |
| `npm run lint:modifies` | vert (202 fichiers touchés depuis `refonte/v3`, client généré exclu) |
| `./gradlew test` (backend, avec le compte `articles@` et les correctifs du 16/12) | **1 287 tests, 0 échec, 0 ignoré** (203 classes, lancée par l'utilisateur le 16/12 ; 1 279 le 15/12) |

Résumés réels des 3 passages e2e du 16/12 (lancés par l'utilisateur, l'un après l'autre, même code) : « 57 passed », « 57 passed », « 57 passed », sans échec, parcours ignoré ni instable. Total attendu annoncé avant le lancement : 57 parcours dans 27 fichiers (`npx playwright test --list`).

Fusion `--no-ff` dans `refonte/v3` et push décidés par l'utilisateur le 16/12.

### 10.7 Écrans à retester (recette)

Catalogue produits (création par famille et nature, filtres, export et import Excel avec la colonne Famille, désactivation refusée pour un article en stock) ; catégories ; matières premières et formulations (identité de l'article) ; formats de conditionnement ; produits phyto ; parc matériel (création, réforme, remise au parc, historique) ; Magasins ; Cas à trancher du catalogue.

## 11. Écrans cassés en production (version actuelle)

Pour information seulement, sans correction sur `main` / `master` (même règle que `1d2-convergence.md` §6).

| Écran | Défaut | Effet |
|---|---|---|
| Fiche du Personnel (modification et création, étape Contacts) ; import Excel des employés | e-mail exigé par le front (`Validators.required`, « Email obligatoire. »), alors que le serveur l'accepte absent | une fiche sans e-mail (fiche ancienne, agent de terrain sans adresse) ne s'enregistre pas à l'écran sans inventer une adresse ; une ligne Excel sans e-mail est refusée. Corrigé en 1e (§4, écart 12) |
