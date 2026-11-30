# Lot 1 — Sous-branche 1c : paramètres datés et listes de choix

Sous-branche `refonte/v3-1c-parametres`, dans les deux dépôts, créée le 27/11/2026 depuis `refonte/v3` (backend `cf14356`, front `9e6b55c`). Conception : `lot-1-conception.md` D7, volet « valeurs en dur » de D16, §4 « 1c ». Lignes F006, F021.

> **Compte rendu final** (30/11/2026). Le compte rendu intermédiaire (point d'étape avant B3, §1 à §7) a été validé le 30/11 ; les étapes suivantes sont décrites aux §8 à §17. **Fusionnée le 30/11/2026** dans `refonte/v3` (`--no-ff`) et poussée : backend `5bb2aff`, front `c395052` ; CI `ci-refonte.yml` verte dans les deux dépôts sur `refonte/v3-1c-parametres` (backend : premier passage en échec, `429 Too Many Requests` de Maven Central à la résolution des dépendances, sans lien avec le code ; vert à la relance).

### Résumé en 10 lignes

1. Préalable : une seule sortie de routeur dans l'espace admin, droits chargés après `/super-admin-login` ; deux parcours e2e.
2. Moteur D7 : catalogue en code, `parametres` versionnée par date d'effet, lecture toujours à une date, date passée refusée (422) hors migration, version atteinte immuable (409), origine de chaque version.
3. Listes de choix datées (`listes_choix`) : modes de paiement, familles d'articles, types de magasin, motifs.
4. Les 5 singletons, les 3 propriétés `application.yml` et les 10 seuils Stock sont des paramètres datés ; valeurs lues identiques avant et après, testées clé par clé.
5. Paie lue sur la période du bulletin (le bulletin de mars recalculé en avril garde les taux de mars) ; date d'effet au 1er du mois, verrouillée par les bulletins validés.
6. Les 4 valeurs du CDC §13.4 qui diffèrent sont programmées au 1er du mois suivant, « proposées, à confirmer » : la Direction confirme ou annule (annexe de `basculement-v3.md`).
7. D16 : plus aucune valeur Cleanic dans le code (`AucuneValeurCleanicTest`) ; identité en paramètres `entreprise.*`, CORS, URL du front et super-admin par variables d'environnement.
8. Jours fériés annulés avec un motif, plus supprimés ; les garde-fous de suppression perdent leur entrée « 1c ».
9. Front : « Seuils et listes », plus aucun seuil en constante (vérifié en CI), écrans des congés, de l'escalade et de la valorisation datés.
10. Backend 1 169 tests / 0 échec ; front 320 specs, lint et build verts, e2e 18 parcours verts 3 fois de suite. Q2 et Q4 restent ouvertes : saisie réservée au super-admin jusqu'à 1g.

## 1. Préalable (front, premier commit `c944a5c`)

| Défaut (`outillage.md` §8) | Correction | Parcours e2e |
|---|---|---|
| 1. `admin.component.html` contenait un second `<router-outlet>` : chaque écran admin rendu deux fois | sortie retirée ; la seule est le `<main data-testid="contenu">` de la sidebar | `ecran-unique.spec.ts` : un seul `GET /api/stock/produits` à l'ouverture de la liste |
| 2. `/super-admin-login` ne chargeait pas les droits des modules | `notifyPermissionsChanged()` après `setToken`, comme l'accueil ; `console.log` du jeton brut retirés ; `data-testid` du formulaire | `connexion-super-admin.spec.ts` : compte Stock connecté par cette page, menu Stock seul, route Stock ouverte |

- `logout()` n'efface toujours pas `modulesAutorises` du `localStorage`. Ce n'est plus gênant : les deux pages de connexion écrasent ces droits avec ceux du nouveau jeton. Je ne l'ai pas corrigé, pour ne pas placer `sidebar.component.ts` sous le lint strict (§7).
- Le `<router-outlet>` de `gestion-privilege.component.html` est inerte : la route n'a pas d'enfant. Il est seulement noté.
- e2e : 9 parcours verts **3 fois de suite** (4,2 min, 5,1 min, 2,8 min).

## 2. Moteur des paramètres (B1, `7394de0`)

**Catalogue** (`services/parametres/CatalogueParametres`, entrées dans `DefinitionsParametres`) : `{cle, libelle, module, type, unite, min, max, valeurParDefaut, valeursPermises, dateReference, premierDuMois, editableDansSeuils, ecranModule, controle}`.
- Types : `ENTIER`, `DECIMAL`, `DUREE` (période ISO 8601 : `P6M`, `P90D`), `BOOLEEN`, `BAREME`, `JSON`, **`TEXTE`, `ENUM`** (écart 1, §8).
- Modules : `entreprise`, `rh`, `terrain`, `stock`, `productionChimie`.
- Le catalogue refuse au démarrage une clé en double, une clé sans le préfixe de son module, un défaut hors bornes.

**Versions** (`entities/parametres/Parametre`, collection `parametres`) : `{cle, valeur, dateEffet, saisiPar, saisiParNom, saisiLe, motif, origine, annulee, annulation{par, parNom, le, motif}, version}`.

**`ParametreService`** :
- `valeurA(cle, date)` et ses variantes typées (`entierA`, `decimalA`, `dureeA`, `booleenA`, `texteA`, `objetA`, `listeA`) renvoient la dernière version non annulée dont la date d'effet est `<= date`, sinon le défaut du catalogue. La date est obligatoire : aucun `now()` implicite.
- `programmer` / `programmerLot` :
  - valeur contrôlée par le catalogue (422 `PARAMETRE_INVALIDE`) ;
  - motif d'au moins 10 caractères ;
  - **date d'effet ≥ aujourd'hui (Dakar)**, sinon 422 `DATE_EFFET_PASSEE` ;
  - doublon `(cle, dateEffet)` : 409 `DOUBLON` ;
  - écriture par `ExecuteurTransactionnel`, avec sa ligne d'audit (`ActionAudit.PARAMETRE`).
- `annuler` : seulement une version future ; une version atteinte ou déjà annulée donne 409 `VERSION_EN_VIGUEUR`. Ligne d'audit `ANNULATION`.
- **Exception de la paie** (votre ajustement du 27/11) : pour une clé `premierDuMois`, la date d'effet est le 1er d'un mois. Elle peut être au plus tôt le 1er du mois en cours, et seulement si aucun bulletin de ce mois n'est validé. Sinon : 422 `DATE_EFFET_PASSEE`.
  - Le contrôle passe par le port `VerrouPeriodePaie`. Sans implémentation, le mois en cours est refusé : c'est le cas jusqu'à B3.
  - Le contrôle est **testé dès B1** (`ParametreServiceTest`, mois verrouillé et non verrouillé). Le branchement aux bulletins validés et son test réel sont dans B3.
- **Cache** : les versions non annulées de chaque clé sont gardées en mémoire et invalidées après le commit. Une seule instance tourne en production ; une seconde instance verrait une saisie au plus tard à son redémarrage (§9).

**Migrations** : `migrations/EcrivainParametresMigration` est le seul chemin d'écriture sans contrôle de date. Il est réservé aux ChangeUnits et aux tests, avec l'auteur `migration` et `DEBUT_HISTORIQUE = 2000-01-01`. Il est rejouable : une version existante n'est pas réécrite.

**Routes** (`/api/parametres`) :

| Route | Droit |
|---|---|
| `GET /catalogue?module=`, `GET /valeurs?module=&date=` | `@droits.peutLireParametres(#module)` : au moins un drapeau du module ; `entreprise` : tout compte actif |
| `GET /{cle}/versions`, `POST /{cle}/versions`, `POST /versions/{id}/annuler` | `DroitsExpr.PARAMETRES_SAISIE` = `@droits.estSuperAdmin()` |

**Index** : `parametres (cle, dateEffet)` unique, en filtre partiel `annulee: false` : une version annulée libère sa date. Il est déclaré dans `IndexesAttendus` (module `parametres`), créé par la ChangeUnit `0110`, et ajouté à `detecter-doublons.js`.

## 3. Listes de choix (B2, `e88ef95`)

- **Catalogue** (`CatalogueListes`, en code) : `entreprise.modesPaiement`, `entreprise.motifsDesactivation`, `entreprise.motifsAnnulation`, `stock.famillesArticles` (attribut `compteComptable`), `stock.typesMagasin`.
- **Éléments** (`listes_choix`) : `{liste, code, libelle, ordre, actif, dateDebut, dateFin, attributs, version}`. La date de fin est exclue : à partir d'elle, l'élément n'est plus proposé.
- **Règles** :
  - date de début passée refusée (422) hors migration ;
  - code `[A-Z0-9_]` unique dans sa liste (409 `DOUBLON`) ;
  - attribut non déclaré refusé ;
  - pas de suppression : un élément se clôture, avec une date (aujourd'hui au plus tôt) et un motif ;
  - écritures auditées (`CREATION`, `MODIFICATION`, `DESACTIVATION`).
- **Routes** `/api/listes-choix` :
  - lecture par module, `GET /{liste}?date=` pour les éléments proposés ce jour-là ;
  - écriture super-admin : `POST /{liste}/elements`, `PUT /elements/{id}`, `POST /elements/{id}/cloturer`.
- **ChangeUnit `0023`** : seules les valeurs que donne le CDC sont écrites.
  - Modes de paiement (§5.7) : Wave, Orange Money, virement, espèces.
  - Six familles d'articles (§8.1), compte comptable à renseigner.
  - Types de magasin (Q5) : central, atelier, déporté.
  - Les deux listes de motifs restent vides, à remplir dans l'écran.
- **Index** (ChangeUnit `0111`, écart 2, §8) : `(liste, code)` unique et `(liste, actif, ordre)`.

## 4. Seuils Stock (B8, avancé avant F1)

| Clé | Valeur reprise | Origine avant 1c | Lue à la date |
|---|---|---|---|
| `stock.valorisation.seuilDerivePct` | 20 % | `ValorisationSupport.SEUIL_DERIVE` + front `seuilDeriveBudgetPct` | fin de la période analysée |
| `stock.valorisation.seuilDeriveCritiquePct` | 40 % | `SEUIL_DERIVE_CRITIQUE` (le front calculait 2 × 20) | fin de la période |
| `stock.valorisation.margeMiniPct` | 15 % | `MARGE_MINI` + front `seuilMargeMinPct` | fin de la période |
| `stock.valorisation.ecartCoutAnormalPct` | 50 % | `ECART_COUT_ANORMAL` + front | jour |
| `stock.tableauBord.dormance` | **P6M** | serveur 3 mois (repli seulement), front 6 mois **toujours envoyés** | fin de la période |
| `stock.appro.nbMoisConsommation` | 3 | `ApprovisionnementService.DEFAULT_N_MOIS` + front | jour |
| `stock.inventaire.seuilEcartJustificationDefautPct` | 5 % | front seulement | planification |
| `stock.plafonds.seuilAlertePct` / `seuilDepassementPct` | 90 % / 100 % | front seulement | jour |
| `stock.analyse.seuilSurconsommationPct` | 30 % | front seulement | jour |

- **ChangeUnit `0020`** : version `2000-01-01`, auteur `migration`, rapport dans `migration_rapports`. Rejouable : une clé déjà renseignée n'est pas réécrite.
- **`services/stockv2/SeuilsStock`** lit ces clés à date. Il remplace les constantes de :
  - `ValorisationSupport` ;
  - `TableauBordFinancierService` (gravité des dérives) ;
  - `CoutSiteService` (surconsommation) ;
  - `MargesService` ;
  - `CoutProduitService` (écart anormal) ;
  - `TableauBordStockService` (dormance ; `moisDormance` reste une surcharge facultative) ;
  - `ApprovisionnementService` (`nMois` facultatif).
- **Test** `SeuilsStockMigrationIT` : chaque clé est identique à l'existant ; le rejeu est sans effet ; une version future ne change rien aujourd'hui, ni dans le service ni dans `GET /valeurs`.

## 5. Front (F1, F2)

**F1, seuils lus sur le serveur** :
- `services/parametres.service.ts` : valeurs d'un module en cache pour la session (une requête), vidé après une écriture ; catalogue, versions, listes ; `dureeEnTexte`, `nombreParametre`.
- Écrans branchés :
  - tableau de bord des stocks : dormance affichée depuis le paramètre, `moisDormance` plus envoyé ;
  - approvisionnement : horizon pré-rempli ; vide, c'est le serveur qui applique le paramètre ;
  - planification d'inventaire : écart proposé ;
  - plafonds : jauges ;
  - comparatif mensuel : seuil proposé.
- Les fonctions pures `classerDerive`, `estRentable` et `estEcartAnormal` reçoivent le seuil en argument. `classerDerive` suit le seuil critique du serveur (40) et non plus 2 × 20 ; ces fonctions n'ont aucun appelant hors de leurs tests.
- `constants/stock*.ts` : 10 clés de seuil et `methodeDefaut` (inutilisée) retirées.
- **`npm run verif:seuils`** (`scripts/verifier-seuils-stock.mjs`, ajouté à `ci-refonte.yml`) : échoue sur tout nombre d'un objet `PARAMETRES_*` hors d'une liste blanche d'affichage, sur toute constante numérique exportée, et sur toute clé nommée comme un seuil.
  - Liste blanche : `pageSize`, `tailleMaxPhotoMo`, `tailleMaxFicheMo`, `intervalRefreshMs`, `topConsommations`, `topProduits`, `topElements`, `nbMoisDefaut`, `nbMoisEvolution`, `nbMoisEvolutionDefaut`, `moisHistoriqueSorties`.
  - Vérifié : vert sur l'état final, rouge sur l'état d'avant (6 seuils détectés).
- Parcours `seuils-stock.spec.ts` : les écrans affichent 6 mois, 3, 5 % et 30 %, et les plafonds se chargent.

**F2, écran « Seuils et listes »** (`adminPage/parametres/seuils-et-listes`, route `/admin/parametres/seuils-et-listes`) :
- **Menu** « Seuils et listes » visible du super-admin seul.
- **`moduleGuard`** : la route exige `parametres.seuils`, qu'aucun compte n'a avant 1g. Seul le super-admin passe, comme le serveur.
- **Onglets** : Entreprise, RH, Terrain, Stock, Production chimie, Listes de choix. Les onglets sans clé affichent « aucune règle chiffrée » jusqu'à B3–B10.
- **Par clé** : libellé, date de lecture, valeur en vigueur, valeurs programmées.
  - Une valeur issue du CDC porte l'étiquette **« proposée (CDC §13.4), à confirmer »**. Elle est prête dès maintenant ; les données arrivent en B9.
  - « Annuler » une valeur programmée, avec un motif.
  - « Programmer » ouvre un panneau latéral : valeur typée et bornée ; date d'effet bornée à aujourd'hui (au 1er du mois en cours pour la paie) ; motif. Il se ferme par Échap ou « Fermer », et affiche le refus du serveur tel quel.
  - Historique repliable.
- **Composites** (barème, objet) : lien vers leur écran de module.
- **Listes** : choix d'une liste, éléments avec dates, ajout daté, clôture motivée.
- **Specs** : `seuils-et-listes.component.spec.ts` (5 tests) et `panneau-programmation.component.spec.ts` (6 tests).
- **Parcours** `seuils-et-listes.spec.ts` (4 tests) :
  - programmer une valeur future, la voir, l'annuler ;
  - date passée refusée : borne `min` de l'écran, message ;
  - ajout d'un élément de liste ;
  - compte Stock sans menu ni accès par l'URL.

## 6. Écart d'ordre avec le plan validé

**B8 (seuils Stock) est passé avant F1** (accepté le 30/11). Le plan plaçait B8 après le point d'étape. Or F1 lit sur le serveur les clés que B8 déclare, et la migration ne fait que reprendre les valeurs d'avant 1c. Le reste de l'ordre est inchangé.

## 7. Tests et vérifications

| Étape | Commit | `./gradlew test` (complet, seul) | Front |
|---|---|---|---|
| Départ (`refonte/v3`) | `cf14356` | 1 111 / 0 échec | 294 / 294 |
| F0 préalable | front `c944a5c` | — | build prod vert, `test:ci` 294/294, `lint:modifies` vert, e2e 9 parcours ×3 verts |
| B1 moteur | `7394de0` | 1 128 / 0 | — |
| B2 listes | `e88ef95` | 1 132 / 0 | — |
| B8 seuils Stock | `a3ee5ed` | 1 135 / 0 (voir note) | — |
| F1 seuils lus sur le serveur | front `503ebe6` | — | vérifié avec F2, ligne suivante |
| F2 « Seuils et listes » | front `7c6ba9a` | — | build prod vert, `test:ci` **313 / 313** (+19), `lint:modifies` vert (41 fichiers), `verif:seuils` vert, e2e **14 parcours ×3 verts** (2,5 min, 2,4 min, 2,3 min) |
| Compte rendu intermédiaire | `7cb47d0` | — | — |
| B3 paie | `2ce2bd5` | 1 143 / 0 | — |
| B4 congés | `787bad7` | 1 137 / 0 (9 tests du singleton remplacés par 4 tests d'intégration, 1 test de tranche retiré) | — |
| B5 escalade | `b15d0c2` | 1 142 / 0 | — |
| B6 chimie et valorisation | `4f8cc2a` | 1 143 / 0 | — |
| B7 propriétés `application.yml` | `d088c5a` | 1 144 / 0 | — |
| B9 propositions du CDC | `42bedd6` | 1 146 / 0 (voir note) | — |
| B10 valeurs de l'entreprise | `fb18fbd` | 1 155 / 0 | — |
| B11 jours fériés | `4c0ac71` | 1 164 / 0 | — |
| Correctif révélé par les e2e de F3 (§12) | `0727498` | **1 169 / 0** | — |
| F3 écrans datés, jours fériés | front `1e3820b` (F4 `db1fbd5`) | — | build prod vert, `test:ci` **320 / 320** (+7), `lint:modifies` vert (59 fichiers), `verif:seuils` vert, e2e **18 parcours ×3 verts** (4,0 min, 3,6 min, 3,5 min) ; le premier passage avait révélé 2 défauts (§12) |

**Note sur B8.** Le premier passage complet a donné 15 échecs, dans `DeclarationSocialeControllerTest` et `GrilleSalarialeControllerTest`, deux classes RH que B8 ne touche pas. C'étaient des `IOException` en lisant le classpath, la mémoire libre du poste étant à 0 Go. Relancées seules, les deux classes passent. Le second passage complet est vert (1 135 / 0), après la fermeture de Firefox. Ces 15 échecs viennent du poste : la limite de mémoire de 8 Go est connue (`outillage.md` §2.6).

**Note sur B9.** La première suite complète a été **arrêtée par Claude Code faute de mémoire** (0,9 Go libre sur 7,8), sans échec de test. Après la fermeture d'Edge et l'arrêt des conteneurs `springboot-backend` et `angular-nginx`, la suite relancée est verte (1 146 / 0). Aucun autre cas de mémoire de B3 à B11 ; aucune suite n'a échoué sur une classe non touchée.

**F1 et F2** ont été vérifiés ensemble, puis committés séparément. F2 ne fait qu'ajouter un écran et une route.

**Corrections faites en cours de route (B3 à B6).**
- B3 : la ChangeUnit `0010` appelait `listCollections` (interdit dans une transaction) pour savoir si la paie était migrée ; elle teste désormais la présence de clés `rh.paie.*`. Deux tests adaptés : `MigrationsIT` (singleton archivé) et `DroitsPaieSecuriteIT` (un corps `{}` donne 400 avant le contrôle de droit).
- B5 et B6 : trois lignes de `DroitsModulesSecuriteIT` retirées ; elles laissaient un drapeau de module faire le PUT des paramètres, désormais réservé au super-admin (la règle est testée dans les tests d'intégration de chaque étape).
- B6 : une migration écrivait un rapport à chaque rejeu ; elle n'en écrit plus que si elle agit.

Lint strict (`lint:modifies`) : chaque fichier touché est entièrement propre. Voici ce qui a été corrigé en passant :
- 23 libellés reliés à leur champ ;
- un `any` et un `!=` du comparatif ;
- un `ReadonlyArray` ;
- 5 imports inutiles de `app.routes.ts` ;
- le `any` de `moduleGuard`.

## 8. Paie, congés, escalade, chimie, valorisation, propriétés (B3 à B7)

| Étape | Clés | ChangeUnit | Lecture à la date | Écran / route |
|---|---|---|---|---|
| B3 paie | 12 `rh.paie.*` (11 taux, plafonds, montants ; barème IR contrôlé) | `0014` : singleton repris clé par clé, renommé `archive_parametres_paie` | **1er du mois du bulletin** (`ParametresPaieService.pourPeriode`) | `GET /api/paie/parametres?date=` ; `PUT {valeurs, dateEffet, motif}` super-admin, auteur tiré du jeton |
| B4 congés | 9 `rh.conges.*` (paliers contrôlés ; plafond enfants `-1` = sans plafond) | `0015` : singleton, sinon `CONGES_JOURS_ACQUIS_PAR_MOIS` / `app.conges.jours-acquis-par-mois` lus au démarrage ; archive | barème de l'exercice N au `min(aujourd'hui, 31/12/N)` (`BaremesParExercice`) | `GET /conges/parametres?date=` ; PUT daté super-admin |
| B5 escalade | 4 délais + destinataires (JSON) `terrain.escalade.*` | `0016` : un délai à 0 reprend le défaut, signalé au rapport ; archive | date de détection (job), date du jour (création, escalade) | `GET ?date=`, PUT daté super-admin ; DTO en `Integer` (un PUT partiel ne remet plus les délais à 0) |
| B6 chimie | `productionChimie.formulation.toleranceTotalPct` | `0017` ; archive | date de la version courante de la formule | PUT daté super-admin |
| B6 valorisation | `stock.valorisation.methodeDefaut` (ENUM) | `0018` : écrite seulement si le singleton en portait une ; archive | date de création du bon | `PUT /valorisation/parametrage {methodeDefaut, dateEffet, motif}` super-admin |
| B7 propriétés | `rh.pointage.toleranceRetardMinutes`, `rh.import.bulkMaxSize` | `0019` : valeurs de l'environnement au démarrage (`RH_POINTAGE_TOLERANCE_RETARD_MINUTES`, `RH_IMPORT_BULK_MAX_SIZE`), sinon 15 et 1000 | date du pointage ; date de l'import | — |

- **Comportements conservés** : sans version saisie, la méthode de valorisation reste « non définie » (alerte `METHODE_NON_DEFINIE`, FIXE appliqué), grâce à `ParametreService.valeurSaisieA` ; la dormance effective reste de 6 mois ; un réglage du serveur (variables d'environnement) est repris tel quel.
- **Paie** : `VerrouPeriodePaieBulletins` (bulletin `VALIDE` ou `PAYE` du mois) branche l'exception de la paie. Le barème IR n'a pas d'écran : il se programme par l'API (`PUT /api/paie/parametres`), et « Seuils et listes » l'affiche en lecture.
- **Tests** : `ParametresPaieMigrationIT`, `BulletinPeriodeIT` (deux versions mars / avril, verrou du mois avec et sans bulletin validé, droits), `ParametresCongesIT` (deux exercices), `ParametresEscaladeIT`, `DetectionAlertesJobTest` (premiers tests du job), `SingletonsModulesIT`, `ProprietesApplicationMigrationIT` (12 et 500 repris tels quels). Aide de test `ParametresDeTest` : service en mémoire, défauts du catalogue.
- Les dépôts des 5 singletons sont supprimés ; `application.yml` n'a plus de bloc `rh:` ni `app.conges`.

## 9. Valeurs du CDC §13.4 en versions futures (B9, ChangeUnit `0021`)

| Clé | Appliquée aujourd'hui | Proposée (CDC §13.4) |
|---|---|---|
| `rh.pointage.toleranceRetardMinutes` | 15 min | 10 min |
| `stock.tableauBord.dormance` | `P6M` | `P90D` |
| `stock.inventaire.seuilEcartJustificationDefautPct` | 5 % | 1 % |
| `terrain.escalade.delaiAbsenceMinutes` | 60 min | 15 min |

- Date d'effet : 1er du mois qui suit l'exécution ; auteur `migration` ; `origine = PROPOSITION_CDC` ; motif « Valeur de départ du CDC §13.4, à confirmer par la Direction ». « Seuils et listes » les étiquette « proposée (CDC §13.4), à confirmer ».
- Une clé qui a déjà une proposition, **même annulée**, n'en reçoit pas d'autre : l'annulation par la Direction est définitive.
- **Correspondances non retenues** : le délai d'alerte de retard Terrain (15 min), qui n'est pas la tolérance de retard du pointage ; la marge de contrat à 15 %, égale à l'existant ; l'écart de rendement de production (5 %), sans paramètre existant.
- `PropositionsCdcIT` : valeurs du jour inchangées, propositions lues au 1er du mois suivant, marqueur lisible par le service et par `GET /api/parametres/{cle}/versions` ; une proposition annulée n'est jamais recréée.
- La demande de confirmation à la Direction est dans l'annexe 1c de `docs/exploitation/basculement-v3.md`.

## 10. Valeurs propres à l'entreprise (B10, D16, ChangeUnit `0022`)

- **Clés `entreprise.*`** (TEXTE, défauts neutres : vides, sauf `nomApplication` = « PointIC ») : `raisonSociale`, `nomApplication`, `signatureEquipe`, `piedDePageMail`, `emailSupport`, `siteWeb`, `ville` ; réservées et vides : `ninea`, `numeroIpresEmployeur`, `numeroCssEmployeur` (CDC §5.7, Q15).
- **`migrations/ValeursEntrepriseInitiales`** : seule classe qui porte les valeurs Cleanic, écrites en version `2000-01-01` ; les e-mails envoyés après la migration sont identiques (`ValeursEntrepriseInitialesIT` compare le pied de page).
- **Gabarits de mail** (mot de passe oublié, congés, bons) : `services/parametres/IdentiteEntreprise` lit l'identité à la date d'envoi et échappe les valeurs ; une valeur vide fait disparaître sa ligne.
- **`EmailService`** : plus de repli sur une adresse en dur ; sans `MAIL_USERNAME`, l'expéditeur n'est pas posé.
- **CORS** : `OriginesAutorisees` devient un bean alimenté par `APP_CORS_ORIGINES` (virgules), **obligatoire en production** (`SecretsRequisVerificateur`) ; vide en dev = origines locales. Un joker global ou de domaine refuse le démarrage. Le tunnel ngrok nommé n'est plus autorisé par défaut : à ajouter à la variable si besoin.
- **`APP_FRONTEND_BASE_URL`** sans défaut en production (obligatoire) ; **`SUPERADMIN_EMAIL`** lu dans l'environnement (sans lui, l'amorçage est sauté avec un avertissement) ; `.env.example` à jour.
- **`architecture/AucuneValeurCleanicTest`** : aucune ligne de code de `src/main/java` ne mentionne « cleanic » (commentaires, nom du paquet et de l'application exclus), hors `ValeursEntrepriseInitiales` et les jeux `demo` / `e2e`.
- Tests adaptés : `OriginesSecuriteIT` (origine locale), `ProfilProdSecuriteIT`, `EmailServiceTest`, `AmorcageSuperadminTest`, `JwtChannelInterceptorTest` ; nouveaux : `OriginesAutoriseesTest`, deux tests vérifiant qu'un mail porte l'identité lue dans les paramètres (`ResetPasswordServiceTest`, `BonMailNotificationServiceTest`).
- Hors 1c : logo, préfixe téléphonique, en-têtes de PDF (rien de paramétrable encore dans le code) ; nom de la base de dev `cleanic` ; fuseau `Africa/Dakar`.

## 11. Jours fériés : annulation tracée (B11)

- `POST /api/temps-presences/jours-feries/{id}/annuler {motif ≥ 10}` remplace le `DELETE`. Garde RH / super-admin : `@PreAuthorize("@droits.peutUnParmi('rh.*')")` et le contrôle du service.
- Le document reçoit `annule` et `annulation{par, parNom, le, motif}`, avec une ligne d'audit `ANNULATION`, dans une même transaction ; une seconde annulation donne 409.
- Les calculs (`datesFeriees` : jours ouvrables, congés, pointage, récapitulatif) et la duplication d'année ignorent un férié annulé ; la liste de l'écran le renvoie, pour l'afficher barré. Un férié annulé ne se modifie pas ; le **recréer à la même date le réactive** (même document, la date étant unique ; audit `REPRISE`).
- Garde-fous : l'entrée « 1c » est retirée de `RoutesSuppressionIT` (la route DELETE est vérifiée absente) et de `SuppressionsInterditesArchTest`.
- Tests : `JourFerieServiceTest` (+7), `JoursFeriesAnnulationIT` (sécurité active : 401, 403, 200, 409, audit, DELETE absent).

## 12. Front (F3, F4)

- **Composant commun** `shared/programmation-datee` : date d'effet (aujourd'hui au plus tôt) et motif (10 caractères), annonce de la version déjà programmée, `champsModifies` ; spec de 5 tests. `MOTIF_MIN` et `aujourdhuiIso` y sont partagés avec « Seuils et listes ».
- **Barème des congés**, **escalade Terrain** : bloc de date d'effet et de motif ; « Enregistrer » programme une version, puis l'écran recharge la valeur du jour. Les autres profils voient l'écran en lecture seule (le serveur refuse de toute façon). Le texte « modifier le barème recalcule tous les exercices » est remplacé : un exercice applique le barème en vigueur à son 31 décembre.
- **Méthode globale de valorisation** (`cout-unitaire`) : choisir une méthode ouvre la date d'effet et le motif ; rien n'est écrit avant « Programmer ». Boutons désactivés hors super-admin.
- **Jours fériés** : « Supprimer » devient « Annuler ce jour férié » (motif obligatoire) ; un férié annulé reste affiché barré, avec l'auteur et le motif, sans action. Le service front écarte les annulés de `getParAnnee` et `datesFeriees` (calculs d'affichage).
- Lint strict : 14 libellés reliés à leur champ et une fonction vide corrigés dans les fichiers touchés.
- **Parcours** `parametres-dates.spec.ts` (4 tests) : barème des congés, escalade, méthode de valorisation (version programmée annoncée, valeur du jour inchangée) ; jour férié créé, motif trop court refusé, annulé, affiché barré.
- **F4** : `CLAUDE.md` du front et `docs/tests/e2e.md` mis à jour.

**Deux défauts trouvés par le premier passage des nouveaux parcours**, corrigés avant le commit de F3 :
1. **Escalade : 500 au lieu d'un refus clair.** L'écran renvoie toutes ses valeurs ; le moteur en faisait autant de versions, y compris pour les valeurs inchangées. Au 1er du mois suivant, `delaiAbsenceMinutes` heurtait la proposition du CDC déjà programmée (index unique), et l'advice Terrain transformait toute exception en 500, y compris les refus du moteur (422, 409).
   - Moteur (`programmerLot`) : une clé dont la valeur ne change pas à la date d'effet est ignorée ; une **autre** valeur déjà programmée pour la clé à la même date donne 409 `DOUBLON` avec un message (l'annuler d'abord) ; rien ne change : 422.
   - `TerrainExceptionHandler` traduit `ParametreException` (422, 409, 404) au format Terrain.
   - Front : les écrans des congés et de l'escalade n'envoient que les champs modifiés (`champsModifies`) ; une proposition du CDC n'est donc jamais écrasée par une valeur que l'utilisateur n'a pas touchée.
   - Tests : `ParametreServiceTest` (+3), `ParametresEscaladeIT` (écran complet : 409 explicite ; champ modifié seul : une version ; date passée : 422), spec `champsModifies`.
2. **Congés : enregistrement impossible sans plafond « enfants ».** L'écran envoie `-1` quand le champ est vide (sentinelle « sans plafond » du service), mais le DTO portait `@Min(0)` : 400 à chaque enregistrement. **Défaut antérieur à 1c** (présent depuis la création de l'écran). `@Min(-1)` ; `ParametresCongesIT` couvre le cas.

## 13. Contrats d'API modifiés

| Route | Avant | Après |
|---|---|---|
| `PUT /api/paie/parametres` | objet `ParametresPaie` + `modifieParNom` | `{valeurs, dateEffet (1er d'un mois), motif}`, super-admin |
| `PUT /api/temps-presences/conges/parametres` | patch RH / super-admin | mêmes champs + `dateEffet`, `motif` ; super-admin |
| `PUT /api/terrain/alertes/parametres` | singleton écrasé | + `dateEffet`, `motif` ; super-admin |
| `PUT /api/production-chimie/parametres` | idem | + `dateEffet`, `motif` ; super-admin |
| `PUT /api/stock/valorisation/parametrage` | `{methodeDefaut}` | `{methodeDefaut, dateEffet, motif}` ; super-admin |
| `GET` des cinq routes ci-dessus | valeur unique | `?date=` facultatif ; réponse avec `dateEffet` et `prochaineDateEffet` |
| `DELETE /api/temps-presences/jours-feries/{id}` | suppression | **retirée** : `POST /{id}/annuler {motif}` |
| `GET /api/temps-presences/jours-feries` | fériés | + `annule`, `motifAnnulation`, `annuleParNom`, `annuleLe` (annulés compris) |
| nouvelles | — | `/api/parametres/*`, `/api/listes-choix/*` |

Règle commune des PUT datés : seuls les champs dont la valeur change à la date d'effet deviennent des versions ; une autre valeur déjà programmée à la même date : 409 `DOUBLON` ; rien ne change : 422 `PARAMETRE_INVALIDE`.

## 14. Écrans à retester (recette)

- Paramètres et accès › **Seuils et listes** : chaque onglet ; programmer puis annuler une valeur ; étiquette « proposée (CDC §13.4), à confirmer » sur les 4 propositions ; listes de choix.
- RH › Congés › **Paramètres** ; Terrain › Alertes › **Paramètres** ; Stock › Valorisation › **Coût unitaire** (méthode globale) : en super-admin (programmation) et avec un autre profil (lecture seule).
- RH › Temps et présences › **Jours fériés** : annuler, recréer à la même date, vérifier le récapitulatif mensuel et un solde de congés sur une période qui contient le jour.
- **Paie** : calcul d'un bulletin d'un mois passé ; programmation d'un taux au 1er du mois suivant (par l'API ou « Seuils et listes »).
- Stock : tableau de bord (dormance 6 mois), approvisionnement, planification d'inventaire, plafonds, comparatif, tableau de bord financier.
- **E-mails** : mot de passe oublié, création d'un bon, étape d'un congé (signature et pied de page inchangés).
- Connexion depuis les adresses de production (CORS) une fois `APP_CORS_ORIGINES` posée ; connexion par `/super-admin-login`.

## 15. Écarts avec la conception (acceptés, reportés dans `lot-1-conception.md`, D7 et D16)

1. **Types `TEXTE` et `ENUM`** ajoutés aux types de D7 : identité de l'entreprise (D16) et méthode de valorisation.
2. **Index des listes dans une ChangeUnit `0111`**, distincte de `0110`.
3. **Champ `origine`** (`SAISIE`, `MIGRATION`, `PROPOSITION_CDC`) sur chaque version (ajustement du 27/11).
4. **Exception de la paie** (ajustement du 27/11) : 1er du mois en cours tant qu'aucun bulletin du mois n'est validé.
5. **Dormance reprise à 6 mois** et non à 3 (la version future du CDC est `P90D`).
6. **Écrans de module conservés et datés**, en plus de « Seuils et listes » (décision du 27/11).
7. **Jours fériés** : annulation tracée dans `rh_jours_feries`, plutôt qu'un portage en liste de choix (décision du 27/11).
8. **Motif d'au moins 10 caractères** pour programmer ou annuler une version.
9. **Barème des congés lu par exercice** (au 31/12 de l'exercice), et non à la date d'une pièce.
10. **Saisie réservée au super-admin** jusqu'à 1g (Q2, Q4).

## 16. Points ouverts

- **Q2 et Q4 non tranchées.** D16 reste « une base par entreprise ». La saisie des paramètres et des listes est réservée au super-admin par le composant `Droits` actuel ; le droit `parametres.seuils` est déclaré (catalogue, `DroitsExpr`, garde du front) pour être branché en 1g.
- **Cache par instance** : suffisant tant que la production n'a qu'une instance ; à revoir si une seconde apparaît (lecture directe, ou invalidation par événement de l'outbox).
- **`classerDerive`, `estRentable`, `estEcartAnormal`** (front) n'ont aucun appelant : à retirer dans la sous-branche Stock (note du 30/11).
- `logout()` (front) n'efface pas `modulesAutorises` ; sans effet visible (§1). Le `<router-outlet>` inerte de `gestion-privilege` est seulement noté.
- La jauge de l'écart d'inventaire et la tolérance de retard changeront au 1er du mois suivant la bascule si la Direction confirme les propositions : à lui rappeler.

## 17. Ce qui reste

- ~~Push, CI et fusion~~ : faits le 30/11/2026. Commits de fusion dans `refonte/v3` : backend `5bb2aff`, front `c395052`.
- **Au basculement** (annexe 1c de `basculement-v3.md`) : poser `APP_CORS_ORIGINES`, `APP_FRONTEND_BASE_URL`, `SUPERADMIN_EMAIL` ; relever les trois variables reprises par les migrations ; décision de la Direction sur les 4 propositions.
- **1g** : brancher `parametres.seuils` (et le niveau SAISIE) à la place de la garde super-admin.
- Lots suivants : constantes de paie du front (`paie.constants.ts`) et de `SanctionService`, enums extensibles vers `listes_choix`, au rythme de leurs lots (D7, « Conséquences »).
