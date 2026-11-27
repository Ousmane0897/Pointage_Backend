# Lot 1 — Sous-branche 1c : paramètres datés et listes de choix

Sous-branche `refonte/v3-1c-parametres`, dans les deux dépôts, créée le 27/11/2026 depuis `refonte/v3` (backend `cf14356`, front `9e6b55c`). Conception : `lot-1-conception.md` D7, volet « valeurs en dur » de D16, §4 « 1c ». Lignes F006, F021.

> **Compte rendu intermédiaire (point d'étape demandé avant B3).** Fait : le préalable (F0), le moteur des paramètres (B1), les listes de choix (B2), les seuils Stock (B8, avancé avant F1, voir §6), la lecture des seuils par le front (F1) et l'écran « Seuils et listes » (F2). Reste : B3 à B7, B9 à B12, F3, F4. **J'attends votre accord avant B3.**

### Résumé

1. **Préalable** : une seule sortie de routeur dans l'espace admin (chaque écran était rendu deux fois, appels d'API doublés) ; `/super-admin-login` charge les droits des modules, et ne journalise plus le jeton. Deux parcours e2e.
2. **Moteur des paramètres** : catalogue des clés en code, collection `parametres` versionnée par date d'effet, lecture à date, date d'effet passée refusée par l'API (422) et acceptée par une migration, version atteinte immuable (409), exception de la paie, origine de chaque version (`SAISIE`, `MIGRATION`, `PROPOSITION_CDC`).
3. **Listes de choix** : collection `listes_choix`, éléments datés et clôturables, listes du lot 1 avec les seules valeurs données par le CDC.
4. **Seuils Stock** : 10 clés, valeurs d'avant 1c conservées (dont la dormance **effective de 6 mois**) ; les services du Stock les lisent à date ; plus aucun seuil dans `front:constants/stock*.ts`, vérifié en CI.
5. **Écran « Seuils et listes »** : une page par module, valeur en vigueur, valeurs programmées (annulables), historique, panneau latéral de programmation ; onglet des listes. Super-admin seul jusqu'à 1g.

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

**B8 (seuils Stock) est passé avant F1.** Le plan plaçait B8 après le point d'étape. Or F1 lit sur le serveur les clés que B8 déclare, et la migration ne fait que reprendre les valeurs d'avant 1c. Le reste de l'ordre est inchangé.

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

**Note sur B8.** Le premier passage complet a donné 15 échecs, dans `DeclarationSocialeControllerTest` et `GrilleSalarialeControllerTest`, deux classes RH que B8 ne touche pas. C'étaient des `IOException` en lisant le classpath, la mémoire libre du poste étant à 0 Go. Relancées seules, les deux classes passent. Le second passage complet est vert (1 135 / 0), après la fermeture de Firefox. Ces 15 échecs viennent du poste : la limite de mémoire de 8 Go est connue (`outillage.md` §2.6).

**F1 et F2** ont été vérifiés ensemble, puis committés séparément. F2 ne fait qu'ajouter un écran et une route.

Lint strict (`lint:modifies`) : chaque fichier touché est entièrement propre. Voici ce qui a été corrigé en passant :
- 23 libellés reliés à leur champ ;
- un `any` et un `!=` du comparatif ;
- un `ReadonlyArray` ;
- 5 imports inutiles de `app.routes.ts` ;
- le `any` de `moduleGuard`.

## 8. Écarts avec la conception (à valider, puis à reporter dans `lot-1-conception.md`)

1. **Types `TEXTE` et `ENUM`** ajoutés aux types de D7 : nécessaires à l'identité de l'entreprise (D16) et à la méthode de valorisation.
2. **Index des listes dans une ChangeUnit `0111`**, distincte de `0110` : une ChangeUnit appliquée ne repasse pas, et les deux arrivent dans deux commits.
3. **Champ `origine`** (`SAISIE`, `MIGRATION`, `PROPOSITION_CDC`) sur chaque version (votre ajustement du 27/11).
4. **Exception de la paie** (votre ajustement du 27/11) : 1er du mois en cours tant qu'aucun bulletin du mois n'est validé.
5. **Dormance reprise à 6 mois** et non à 3 : R.3 et D7 citaient « 3 mois côté serveur » ; c'était un repli, le front envoyait toujours 6. La version future du CDC (90 jours) viendra en B9.
6. **Écrans de module conservés et datés**, en plus de « Seuils et listes » (décision du 27/11) : ce sera fait en B4 à B6 et F3.
7. **Jours fériés** : annulation tracée dans `rh_jours_feries`, plutôt qu'un portage en liste de choix (décision du 27/11, B11).
8. **Motif d'au moins 10 caractères** pour programmer ou annuler une version, comme pour l'annulation d'une pièce (1b).

## 9. Points ouverts

- **Q2 et Q4 non tranchées.** D16 reste « une base par entreprise ». La saisie des paramètres et des listes est réservée au super-admin par le composant `Droits` actuel. Le droit `parametres.seuils` est déclaré (catalogue, `DroitsExpr`, garde du front) pour être branché en 1g.
- **Cache par instance** : suffisant tant que la production n'a qu'une instance ; à revoir si une seconde instance apparaît (lecture directe, ou invalidation par événement de l'outbox).
- **`classerDerive`, `estRentable`, `estEcartAnormal`** (front) n'ont aucun appelant : ce sont des restes de 7.6 ; à retirer dans une sous-branche Stock.

## 10. Ce qui reste (après votre accord)

- **B3** paie (`0014`) : lecture sur la période du bulletin, `VerrouPeriodePaie` branché.
- **B4** congés (`0015`, avec la propriété `app.conges.jours-acquis-par-mois`).
- **B5** escalade (`0016`).
- **B6** production chimie (`0017`) et méthode de valorisation (`0018`).
- **B7** propriétés `application.yml` restantes (`0019`).
- **B9** valeurs du CDC en versions futures (`0021`, `PROPOSITION_CDC`).
- **B10** valeurs propres à Cleanic (`0022`, CORS et super-admin par variables d'environnement, `AucuneValeurCleanicTest`).
- **B11** jours fériés.
- **B12** documentation : compte rendu final, annexe de `basculement-v3.md`, `CLAUDE.md`, écarts reportés.
- **F3** écrans de module datés et jours fériés ; **F4** documentation front.
