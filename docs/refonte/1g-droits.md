# Lot 1 — Sous-branche 1g : comptes, profils, droits à 5 niveaux, masquage, journal des accès

Branche `refonte/v3-1g-droits`, créée le 01/12/2026 dans les deux dépôts : backend depuis `ad2f60b`, front depuis `9bb927a`. Elle met en œuvre la conception `docs/refonte/lot-1-conception.md` : D9, D6 pour le journal des accès, section 1g et décisions du 01/12 sur la Directrice. Lignes F010, F011, F012 et F018. Plan validé le 01/12, avec les corrections C1 à C7.

> **Compte rendu final** (09/12/2026). Point d'arrêt 1 (préalable Jest) au §1 ; point d'arrêt 2 (backend B0 à B14, validé le 02/12) aux §0 et §2 à §8 ; corrections V1 à V4 du 02/12 ; phase F (écrans) au §10. Rien n'est fusionné ni poussé.

### Résumé en 10 lignes

1. Un seul modèle de compte (`comptes`) : INTERNE depuis une fiche du Personnel, EXTERNE daté, AGENT, TECHNIQUE ; `login` et `utilisateur` archivés.
2. Droits à 5 niveaux par sous-rubrique, cumulés sur les profils, relus en base ; 16 profils de départ du CDC §13, droits sensibles jamais par défaut.
3. La Directrice (ex-super-admin) porte DIRECTION + ADMIN : 16 décisions de service sur 16 conservées, 0 route perdue en lecture ou en décision, 90 routes de saisie retirées (acceptées le 02/12).
4. Les autres comptes migrés gardent exactement leurs décisions (profils `MIGRE-n`, 5 880 décisions de route comparées) ; revue après la bascule (`0028`).
5. Masquage `@Sensible` en lecture (`_masques`), en écriture (403 `CHAMP_SENSIBLE`, valeur absente conservée) et dans les exports.
6. Jeton d'accès de 15 min en mémoire, cookie HttpOnly de rafraîchissement (rotation, grâce de 30 s pour plusieurs onglets), fermeture après 30 min d'inactivité.
7. Verrouillage après 3 échecs, journal des accès (identifiants masqués), garde-fous DIRECTION / ADMIN.
8. Front : client `ng-openapi-gen`, `DroitsService` sur `/api/moi/droits` (fin des rôles), écrans Comptes, Profils et Journal des accès, affichage « — masqué ».
9. Front : tests Karma → Jest ; e2e : 10 nouveaux parcours dans 4 fichiers (comptes et profils, masquage, session, journal), les 18 anciens portés sur les comptes 1g ; 28 verts 3 fois de suite.
10. Mesures : voir §10.6.

## 0. En tête du point d'arrêt 2

### 0.1 Directrice : décisions avant (super-admin) et après (DIRECTION + ADMIN)

Mesuré par `MigrationDirectriceIT` : le jeu d'avant 1g est migré par le vrai code de la migration `0025`, puis chaque décision est recalculée et comparée à celle capturée sur le code d'avant 1g (`decisions-avant.json`, commit B0).

**Décisions de service** (contrôles écrits dans les services) : **16 sur 16 conservées**.

| Décision | Avant | Après | Portée après 1g par |
|---|---|---|---|
| Valider, refuser, annuler un bon d'entrée ou de sortie | oui | oui | TOUT sur `stock.bonsEntree` et `stock.bonsSortie` |
| Clôturer un inventaire | oui | oui | VALIDATION sur `stock.inventaires` |
| Annuler un inventaire | oui | oui | TOUT sur `stock.inventaires` |
| Supprimer un article ou une catégorie | oui | oui | TOUT sur `stock.catalogue` |
| Agir sur les bons de tous les auteurs | oui | oui | VALIDATION sur `stock.workflowValidation` |
| Destinataire du mail de création d'un bon | oui | oui | VALIDATION sur `stock.workflowValidation` |
| Congés : valider aux niveaux 1, 2 et 3 (Direction) | oui | oui | droit sensible `VALIDER_EN_DERNIER` |
| Congés : déposer pour tous, lire tout, déposer pour ses subordonnés | oui | oui | `VALIDER_EN_DERNIER` |
| Congés : destinataire de la Direction générale | oui | oui | `VALIDER_EN_DERNIER` |
| Congés : destinataire RH (validateur de niveau 2) | non | non | VALIDATION sur `rh.conges` (DIRECTION n'a que LECTURE) |
| Vue complète du dossier employé | oui | oui | LECTURE sur `rh.dossierEmploye` |
| Connexion | oui | oui | compte actif |

**Routes** : 420 comparées ; **330** autorisées avant et après ; **0 différence interdite** (aucune lecture perdue, aucune route de décision perdue, aucune route gagnée) ; **90 différences admises** (93 au point d'arrêt 2 : les 3 routes d'alertes Terrain sont rendues, voir ci-dessous), toutes de la même règle, **acceptées le 02/12** :

| Règle | Justification | Routes |
|---|---|---|
| `SAISIE_HORS_DECISION` | CDC §13, Direction Générale : « Tout, en lecture. Validation finale. » La saisie courante (créer, modifier, supprimer une fiche ou une pièce hors décision) revient aux profils des modules. | 90 |

Par module : formations 14, matériel Terrain 7, contrats 7, phytosanitaire 6, stock chimie 6, dossiers employés 5, contrôles Terrain 4, absences 4, formulations 4, contrôle qualité chimie 4, sanctions 4, sites clients 3, interventions 3, plafonds 3, formats de conditionnement 3, grille salariale 3, déclarations sociales 3, prix de vente et méthode de valorisation d'un article 2, module legacy `employe-complet` 5. Liste complète en annexe A.

**Vérifications du 02/12 (CDC d'abord, puis test)** :

| Routes | CDC | Décision | Test |
|---|---|---|---|
| `POST /api/terrain/alertes/{id}/traiter`, `/justifier`, `/escalader` | §6.4 : une alerte non prise en charge « remonte à la Direction » au bout de trente minutes ; le délai mesuré va jusqu'à « la première action du destinataire ». Le code escalade jusqu'au niveau `DIRECTION_GENERALE`. | **Rendues à DIRECTION** : `terrain.alertes` en SAISIE (`ProfilsDeDepart`, ChangeUnit `0027` pour une base où la `0024` est passée). `escalader` suit, les droits se réglant par sous-rubrique ; sans effet au niveau le plus haut. | `MigrationDirectriceIT.la_directrice_traite_et_justifie_une_alerte_escaladee` (alerte au niveau Direction, traitée puis justifiée : 200), `DecisionsDirectionMigrationIT` |
| `PATCH /api/stock/produits/{id}/prix-vente` (et `/valorisation`) | §9.7 : « Catalogue et tarifs : prix public, prix revendeur, remise par quantité » relèvent de la Vente de produits (Commercial). La Direction n'intervient que sur un devis sous la marge nette minimale (§13, circuits) et par la simulation (§4.4, en lecture). | **Restent retirées** : ce n'est pas une décision de Direction. | inchangé (annexe A) |

**Routes retirées par 1g** : `/api/superadmin` (5 routes), remplacées par `/api/parametres/comptes`, ouvertes à la Directrice par ADMIN, comme `/api/parametres/profils` et `/api/parametres/journal-acces`.

**Constat corrigé en cours de route** : lire les paramètres d'un module **inconnu** (`GET /api/parametres/valeurs?module=inconnu`) donnait 404 au super-admin et donnait 403 après 1g. L'oracle ne testait que les modules connus ; `ParametresSecuriteIT` l'a révélé. Corrigé : un module inconnu suit la règle de la liste complète (`parametres.seuils` en lecture, donc ADMIN), et le service répond 404.

**Question.** Parmi les 93 routes perdues figure la création des sites clients et des fiches du Personnel. Or la décision Q10 dit : « pendant le développement, le super-admin crée ces fiches ». Après 1g, la Directrice ne le peut plus. Je vois trois options :
- un autre compte, à qui elle attribue le profil du module concerné (Responsable Exploitation pour les sites, Responsable RH pour le Personnel) ;
- un profil de développement « saisie des référentiels », que la Directrice s'attribue… ce qui est impossible (pas d'auto-modification), donc un second compte DIRECTION ;
- rien à faire si les fiches sont créées par le jeu de démonstration (profil `demo`).
À trancher : voir §8.

### 0.2 Résultat de `MigrationDroitsIT`

| Mesure | Valeur |
|---|---|
| Comptes comparés (hors Directrice) | 14 (RH, RH avec tableau de bord, contrôleur de stock, magasinier, analyste stock, superviseur, exploitation, chimiste, tableau de bord seul, QHSE, paie, compte désactivé, compte sans droit, compte présent seulement dans `login`) |
| Routes comparées | 420 |
| Décisions de route comparées | **5 880** (décision effective : route et contrôle de service) |
| Décisions de service comparées | **224** |
| Écarts non admis | **0** |
| Écarts admis | **5** (ci-dessous) |
| Routes nouvelles, hors comparaison | 20 (`/api/moi/droits`, `/api/parametres/comptes…`, `/profils…`, `/journal-acces`, `/api/login/rafraichir`, `/deconnexion`) |

Écarts admis : **5** depuis le 02/12. D'abord les 4 routes d'écriture des absences pour `exploitation@migration.test` (`POST`, `PUT`, `DELETE`, `POST …/justificatif`) : condition de l'écart 5, qui écrit une absence doit voir ses données de santé (CDC §14), donc l'écriture exige SAISIE sur `rh.absences` ; l'Exploitation garde la lecture des absences, sans les champs de santé. Ensuite `orphelin.rh@migration.test`, compte présent **seulement dans `login`** avec le rôle RH. L'ancien code lui donnait les droits RH mais ne le notifiait pas comme validateur RH (la liste lisait `utilisateur`). Après 1g, un validateur RH est aussi notifié. Aucun cas réel attendu (l'ancien écran créait toujours les deux documents) ; la migration le signale dans son rapport (remarque « compte présent seulement dans login »), que le prestataire renverra.

Le test vérifie aussi : collections archivées (`archive_login` 15, `archive_utilisateur` 13), chaque compte rattaché à sa fiche, périmètre vide (C6), aucun profil `MIGRE-SUPERADMIN`, rejeu sans effet.

### 0.3 Routes dont le niveau est déclaré explicitement

Vérifié par `NiveauxExplicitesArchTest` (C5) : toute route POST, PUT, PATCH ou DELETE dont le chemin se termine par `valider`, `refuser`, `approuver`, `annuler`, `cloture`, `cloturer`, `decider` ou `validation` déclare VALIDATION ou TOUT.

| Route | Niveau |
|---|---|
| `POST /api/stock/bons-entree/{id}/valider`, `/refuser` | VALIDATION sur `stock.bonsEntree` |
| `POST /api/stock/bons-entree/{id}/annuler` | TOUT sur `stock.bonsEntree` |
| `POST /api/stock/bons-sortie/{id}/valider`, `/refuser` | VALIDATION sur `stock.bonsSortie` |
| `POST /api/stock/bons-sortie/{id}/annuler` | TOUT sur `stock.bonsSortie` |
| `POST /api/stock/inventaires/{id}/cloture` | VALIDATION sur `stock.inventaires` |
| `POST /api/stock/inventaires/{id}/annuler` | TOUT sur `stock.inventaires` |
| `POST /api/stock/inventaires/{id}/validation` | **SAISIE (exception)** : étape « validation des comptages », ouverte à tout porteur du drapeau avant 1g ; la décision est la clôture |
| `DELETE /api/stock/produits/{id}`, `DELETE /api/stock/categories/{id}` | TOUT sur `stock.catalogue` |
| `POST /api/stock/chantiers/{id}/cloture` | VALIDATION sur `stock.chantiers` |
| `PUT /api/paie/bulletins/{id}/valider` | VALIDATION sur `rh.calculBulletin` |
| `PUT /api/paie/bulletins/{id}/annuler` | TOUT sur `rh.calculBulletin` |
| `PUT /api/developpement-rh/evaluations/{id}/valider` | VALIDATION sur `rh.evaluations` |
| `PUT /api/gestion-personnel/documents/{id}/valider` | VALIDATION sur `rh.documents` |
| `POST /api/temps-presences/heures-supplementaires/{id}/valider`, `/refuser` | VALIDATION sur `rh.heuresSupplementaires` |
| `POST /api/temps-presences/conges/demandes/{id}/valider`, `/approuver`, `/refuser` | `verifieParLeService('VALIDATION')` : le circuit tranche (supérieur, RH, Direction) |
| `POST /api/temps-presences/jours-feries/{id}/annuler` | `peutUnParmi('rh.*')` et `verifieParLeService('TOUT')` : le service exige validateur RH ou Direction |
| `POST /api/terrain/planning/affectations/{id}/annuler` | VALIDATION sur `terrain.planning` |
| `POST /api/production-chimie/ordres/{id}/annuler` | VALIDATION sur `productionChimie.ordresFabrication` |
| `POST /api/parametres/versions/{id}/annuler`, `POST /api/listes-choix/elements/{id}/cloturer` | TOUT sur `parametres.seuils` |
| Saisie des paramètres datés et des listes, PUT des écrans de paramètres de module (paie, congés, escalade, chimie, valorisation) | SAISIE sur `parametres.seuils` (fin de la garde super-admin de 1c) |
| Comptes et profils : `/desactiver`, `/reactiver`, `/reinitialiser-mot-de-passe` | SAISIE sur `parametres.utilisateurs` / `parametres.profils` |
| `GET /api/parametres/journal-acces` | LECTURE sur `parametres.journaux` |

**Routes POST de lecture passées en LECTURE : aucune.** L'inventaire statique des routes d'écriture gardées seulement par une sous-rubrique de lecture pure, ou par un joker de module, ne trouve que l'annulation d'un jour férié, tranchée par le service. `MigrationDroitsIT` confirme qu'aucune décision n'a été perdue par la déduction GET / POST (le compte « analyste stock », qui n'a presque que des sous-rubriques de lecture pure, garde ses 109 routes).

### 0.4 Profils `MIGRE-*` créés sur le jeu de test, avec leurs droits sensibles

| Profil | Comptes du jeu | Droits sensibles | Sous-rubriques |
|---|---|---|---|
| MIGRE-1 | analyste stock (BACKOFFICE, 19 drapeaux Stock d'analyse) | CA_SITES, PRIX_ACHAT, EXPORTER | 19 (presque toutes en LECTURE) |
| MIGRE-2 | chimiste (RESPONSABLE_CHIMIE) | EXPORTER | 7 (ordres de fabrication en VALIDATION) |
| MIGRE-3 | contrôleur de stock (CONTROLEUR_STOCK, 27 drapeaux) | CA_SITES, PRIX_ACHAT, EXPORTER | 27 (catalogue TOUT, inventaires et workflow VALIDATION, bons SAISIE) |
| MIGRE-4 | compte désactivé (MAGASINIER) | CA_SITES, PRIX_ACHAT, EXPORTER | 3 |
| MIGRE-5 | exploitation (EXPLOITATION) | EXPORTER | 6 (dont `rh.congesEquipe` SAISIE) |
| MIGRE-6 | magasinier | CA_SITES, PRIX_ACHAT, EXPORTER | 7 (chantiers VALIDATION) |
| MIGRE-7 | RH, et le compte présent seulement dans `login` avec le rôle RH | SALAIRES, EXPORTER | 18 (tout `rh.*` en TOUT) |
| MIGRE-8 | paie (RESPONSABLE_IT, drapeaux RH de paie) | SALAIRES, EXPORTER | 8 |
| MIGRE-9 | QHSE | EXPORTER | 4 (évaluations VALIDATION) |
| MIGRE-10 | RH avec tableau de bord | SALAIRES, EXPORTER | 19 |
| MIGRE-11 | superviseur | EXPORTER | 6 (planning VALIDATION) |
| MIGRE-12 | tableau de bord seul (avec le drapeau `admin`, ignoré : il n'ouvrait aucune route) | EXPORTER | 1 |

Le compte sans aucun droit ne reçoit aucun profil. La Directrice reçoit DIRECTION + ADMIN. VALIDER_EN_DERNIER n'est donné à aucun profil migré. Détail complet : `build/rapports-1g/migration-droits.txt`, produit par le test.


## 1. Préalable : tests unitaires du front passés de Karma à Jest

| Étape | Commit (front) | Contenu |
|---|---|---|
| J1 + J2 | `71bc410` | Outillage Jest et conversion des 48 specs |
| J3 | `a748b04` | CI (`ci-refonte.yml`) et `CLAUDE.md` du front |

**Outillage**
- Paquets : `jest` 29.7, `jest-preset-angular` 14.6 (compatible Angular 19.2), `jest-environment-jsdom`, `@types/jest`.
- Paquets retirés : `karma*`, `jasmine-core` et `@types/jasmine`. La cible `test` d'`angular.json` et `src/test.ts` sont supprimés.
- `npm test` joue toutes les suites (`jest.config.js`).
- `npm run test:ci` utilise `jest.ci.config.js`, qui reprend la même liste de 7 suites exclues que l'ancienne configuration Karma `ci`.
- `setup-jest.ts` ajoute deux éléments absents de jsdom : `global = window`, dont STOMP a besoin (comme `src/polyfills.ts`), et `crypto.randomUUID`, utilisé par `PointageService` pour l'identifiant d'appareil.

**Conversion**
- Les conversions ont été faites par un script, puis reprises à la main :
  - `jasmine.createSpyObj` devient `creerEspion`, une aide typée dans `src/testing/espions.ts` qui renvoie un `jest.Mocked<T>` ;
  - `jasmine.SpyObj` devient `jest.Mocked` ;
  - `.and.returnValue`, `.and.callFake` et `.and.callThrough` deviennent `mockReturnValue`, `mockImplementation` et `jest.spyOn` ;
  - `toBeTrue()` / `toBeFalse()` deviennent `toBe(true)` / `toBe(false)` ;
  - `jasmine.any` devient `expect.any`, et `spyOnProperty` devient `jest.spyOn(…, 'get')`.
- **Piège évité** : un `spyOn` Jasmine sans `.and` remplace la méthode, alors que `jest.spyOn` l'appelle. Ces cas sont convertis en `jest.spyOn(...).mockImplementation()` pour garder le même comportement.
- `withContext` n'existe pas sous Jest. Les deux assertions concernées comparent maintenant un objet `{statut, résultat}`, ce qui garde le contexte dans le message d'échec.
- Les 33 fichiers touchés sont rendus propres au lint strict (`lint:modifies`). Il y avait 32 erreurs anciennes, surtout des `any`.

**Résultats**

| Mesure | Karma (avant) | Jest (après) |
|---|---|---|
| `npm run test:ci` | **320 / 320** | **320 / 320** |
| Suite complète | — (la référence d'`outillage.md` date d'avant 1c) | 325 / 345, seulement dans les 7 suites exclues |
| `ng build` | vert | vert |
| `lint:modifies` | — | vert, 33 fichiers |

- Le nombre de tests par fichier est identique à celui des sources, sauf pour deux suites qui créent leurs tests par boucle (`conge-permissions`, `stock-v2-pieces`). Karma les comptait aussi.
- **Écart avec le brief** : celui-ci annonçait 294 tests dans `test:ci`. Le nombre réel au départ était 320 : 1c en a ajouté 26 après le compte rendu de l'outillage. La cible retenue est donc 320.
- La mise à jour d'`outillage.md` §6 est faite.

## 2. Backend : ce qui a été fait (B0 à B14)

| Étape | Contenu |
|---|---|
| B0 | `ContratOpenApiExportIT` : contrat OpenAPI trié, écrit dans `build/openapi` et dans le dépôt front (`openapi/pointic-api.json`, versionné à F1). Capture des décisions d'avant 1g : `decisions-avant.json` (425 routes, 17 décisions de service, 15 comptes), oracle des tests de migration. |
| B1 | Modèle : `comptes`, `profils`, `jetons_rafraichissement`, `tentatives_connexion`, `codes_usage_unique`, `journal_acces` ; énumérations (`NiveauDroit`, `DroitSensible`, `TypeCompte`…) ; `CatalogueDroits` (les 62 sous-rubriques d'avant, `dashboard`, `parametres.*`, `referentiels.*`, `rh.congesEquipe`) ; 17 index (ChangeUnit `0112`, dont 3 TTL ; `IndexAttendu` sait désormais déclarer un TTL) ; paramètres datés `securite.*`. |
| B2 | Profils de départ du CDC §13 (16, ChangeUnit `0024`), DIRECTION avec ses décisions (C1), ADMIN technique. |
| B3 | `Droits` réécrit sur 5 niveaux, relu en base (`ServiceDroits`, cache 30 s) ; niveau déduit de la méthode HTTP ; `sensible`, `dansPerimetre`, `verifieParLeService`, `connecte` ; fin d'`estSuperAdmin` ; `PARAMETRES_SAISIE` = `parametres.seuils` SAISIE (fin de la garde de 1c) ; niveaux explicites sur les 26 routes de décision (C5). |
| B4 | `HabilitationStock`, `CongeIdentiteService`, `JourFerieService`, `CongeDestinataireService`, `BonMailNotificationService`, `AlerteService` en niveaux et droits sensibles (plus aucun rôle). `ParametresCongesService` n'avait pas de contrôle de rôle ; `ParametresPointageService` n'existe pas. |
| B5 | Migration `0025` (copie en transaction, `ConversionDroitsAvant1g`), `0026` (archivage hors transaction, C4) ; `AmorcageSuperadmin` réécrit ; `E2eComptesSeed` réécrit (Directrice, stock, compte limité, administrateur désigné, fiche sans compte). Suppression de `User`, `Utilisateur`, `RoleAdmin`, `ModulesAutorises`, `UtilisateurController`, `LoginService`, `UtilisateursService`, `CongeModuleEnricher`. |
| B6 | Masquage : `@Sensible(DroitSensible…)` sur les champs réels (grille, bulletins, dossier, déclarations, employé legacy ; prix d'achat et coûts ; prix de vente et marges ; données de santé des absences) ; lecture (`_masques`), écriture (`ProtectionChampsSensibles`, C2), exports serveur (`ColonnesExport`, C7), `EXPORTER` sur les routes d'export, export de la paie tracé. |
| B7 | API `/api/parametres/comptes`, `/profils`, `/journal-acces` avec garde-fous ; listes réduites pour l'écran Comptes (fiches sans compte, sites). |
| B8 | Sortie d'un employé : `dateSortie` sur le dossier, événement `EMPLOYE_SORTI`, consommateur, désactivation programmée (`DesactivationsProgrammees`, chaque jour à 00 h 05). |
| B9 | Connexion : jeton d'accès court sans droits, cookie de rafraîchissement (rotation, grâce de 30 s, inactivité avec marge), déconnexion, verrouillage par identifiant saisi, e-mail inconnu traité pareil, compte désactivé après mot de passe juste, double authentification posée et désactivée. |
| B10 | `GET /api/moi/droits` (droits calculés des congés compris) ; jeton AGENT limité à `/api/moi/**`. |
| B11 | Journal des accès (connexions, échecs, verrouillages, refus 403, changements de droits, exports de la paie) ; périmètre appliqué aux sites et aux dossiers employés. |
| B12 | Tests de la section 1g (§4). |
| B13 | Annexe 1g de `docs/exploitation/basculement-v3.md` (contrôles, cookie, retour arrière), `CLAUDE.md`, écarts dans `lot-1-conception.md` (D9). |
| B14 | Contrat OpenAPI régénéré (front, `openapi/pointic-api.json`). |

**Commits** : voir §9. Les étapes B1 à B11 n'ont pas pu être commitées une à une : la bascule vers `comptes` supprime `User` et `Utilisateur`, et aucun état intermédiaire ne compile ni ne passe la suite. Elles sont regroupées en un commit de code et de tests, vérifié par la suite complète, puis un commit de documentation. C'est un écart à la règle « un commit par étape ».

## 3. Migrations

| ChangeUnit | Transaction | Effet |
|---|---|---|
| `0024-profils-de-depart` | oui | 16 profils du CDC §13 ; un profil existant n'est pas réécrit |
| `0025-comptes` | oui | `utilisateur` + `login` → `comptes` (même id) ; Directrice = DIRECTION + ADMIN ; profils `MIGRE-n` ; fiche rattachée si un seul dossier porte l'e-mail, sinon `aRelier` ; e-mail en double = rapport et refus de démarrer |
| `0026-archivage-comptes` | non (C4) | `login` → `archive_login`, `utilisateur` → `archive_utilisateur` |
| `0112-index-comptes` | non | 17 index, dont 3 TTL |

Toutes rejouables, avec un rapport dans `migration_rapports` (comptages, comptes à relier, remarques, rejets ; e-mails masqués). Procédure du prestataire et retour arrière : annexe 1g de `docs/exploitation/basculement-v3.md`.

## 4. Tests

Suite complète du backend : voir §9 (nombre exact et résultat).

Nouveaux tests de la section 1g :

| Test | Vérifie |
|---|---|
| `MigrationDroitsIT` | 5 880 décisions de route et 224 de service identiques avant et après la migration (hors Directrice), archives, rattachement aux fiches, périmètre vide, rejeu |
| `MigrationDirectriceIT` | tableau avant / après de la Directrice (§0.1) |
| `NiveauxExplicitesArchTest` | C5 (§0.3) |
| `NiveauxDroitsIT` | LECTURE refusée en écriture, SAISIE en validation, VALIDATION en annulation, TOUT autorise l'annulation ; joker de module ; `/api/moi/droits` |
| `MasquageSensibleIT` | lecture masquée et `_masques` ; écriture sans le droit (salaire inchangé en base, 403 `CHAMP_SENSIBLE`) ; export sans PRIX_ACHAT (colonne vide) ; export serveur sans EXPORTER (403) et sans SALAIRES (colonnes vides) ; données de santé |
| `ProfilsDirectionAdminIT` | ADMIN sans route métier ; DIRECTION lit tout ; création depuis une fiche, accès EXTERNE daté, attribution et retrait d'ADMIN ; ADMIN désigné refusé ; auto-modification refusée ; dernier compte DIRECTION (409) ; journal |
| `PerimetreEtSortieIT` | périmètre sites et employés ; périmètre vide = tous ; sortie immédiate (jeton suivant en 403) et programmée |
| `ConnexionComptesIT` | jeton sans droits et cookie HttpOnly ; 3 échecs = verrou (même avec le bon mot de passe) ; déverrouillage ; e-mail inconnu (mêmes codes et corps, même blocage) ; compte désactivé après mot de passe juste ; journal sans identifiant en clair |
| `RafraichissementJetonIT` | rotation ; deux onglets simultanés dans la grâce (même successeur, pas de révocation) ; réutilisation après la grâce (famille révoquée) ; inactivité au-delà et en deçà de la marge ; compte désactivé ; déconnexion |
| `AmorcageSuperadminTest`, `MyUserDetailsServiceTest` | réécrits sur `comptes` |

Tests du lot 0 conservés : `SecuriteITBase` garde ses aides (`jetonAvec`, `jetonUtilisateur`, `jetonSuperAdmin`), qui créent désormais un compte par la **même conversion que la migration** : chaque test du lot 0 vérifie aussi que la migration garde la décision. Changements : `GestionComptesSecuriteIT` (nouvelle API), les trois annulations de `DroitsModulesSecuriteIT` (le refus, déjà fait par le service, est porté par la route : test dédié), tests de connexion et de réinitialisation portés sur `comptes`, `LoginControllerTest` (tranche) remplacé par `ConnexionComptesIT`.

## 5. Contrats d'API modifiés (à annoncer au front)

- `/api/superadmin/**` supprimé, remplacé par `/api/parametres/comptes` (création depuis `employeId` ou EXTERNE avec `dateExpiration`, `PUT` des profils et du périmètre, `/desactiver {motif}`, `/reactiver`, `/reinitialiser-mot-de-passe`, `/fiches-sans-compte`, `/sites`), `/api/parametres/profils` (`/catalogue`), `/api/parametres/journal-acces`.
- `POST /api/login` : corps `{token, mustChangePassword}` ; cookie `pointic_rt` ; échec 401 `IDENTIFIANTS_INVALIDES` (JSON, plus de texte) ; 423 `COMPTE_VERROUILLE` ; 403 `COMPTE_DESACTIVE`.
- Nouvelles routes : `POST /api/login/rafraichir` (401 `SESSION_EXPIREE`), `POST /api/login/deconnexion` (204), `GET /api/moi/droits`.
- JWT : `sub`, `compteId`, `type`, `employeId` seulement (plus de `modules`, `role`, `prenom`, `nom`, `poste`, `mustChangePassword`) ; durée 15 min.
- `_masques` dans les DTO concernés ; 403 `CHAMP_SENSIBLE` à l'écriture.
- Routes de décision : un porteur de SAISIE reçoit désormais 403 à la route (il recevait déjà 403 du service).
- Exports serveur sous `EXPORTER`.
- `DossierEmployeDto.dateSortie` et `DossierEmployeStatutRequest.dateSortie` (facultatives, `yyyy-MM-dd`).
- Codes : 403 `AUTO_MODIFICATION`, `RESERVE_DIRECTION`, `CHAMP_SENSIBLE` ; 409 `DERNIERE_DIRECTION`, `COMPTE_EXISTANT`.

## 6. Écarts avec la conception

Reportés dans `lot-1-conception.md` (D9, « Écarts de la sous-branche 1g ») : 10 acceptés le 01/12 et 6 proposés, **acceptés le 02/12** (le 5 sous condition, voir ci-dessous) :
1. sous-rubrique `rh.congesEquipe` (ancien rôle EXPLOITATION) ;
2. « agir sur les bons de tous les auteurs » = VALIDATION sur `stock.workflowValidation`, distinct de la validation d'un bon ;
3. collection `tentatives_connexion` (blocage par identifiant saisi, nécessaire pour l'e-mail inconnu) ;
4. réglages de connexion en paramètres datés entiers `securite.*` (le type DUREE ne compte qu'en jours et en mois) ;
5. données de santé masquées en lecture seulement, pas en écriture. **Condition du 02/12** : qui écrit une absence voit sa santé. L'écriture des absences exige SAISIE sur `rh.absences` (`TempsPresencesAbsenceController.ECRITURE`), `rh.conges` et `rh.dossierEmploye` n'ouvrent plus que la lecture ; testé par `MasquageSensibleIT.qui_ecrit_une_absence_voit_ses_donnees_de_sante` ;
6. paramètres métier des modules laissés sous `parametres.seuils`.

Autres écarts, propres à l'exécution :
- **`SecretsRequisVerificateur`** : la vérification des variables d'amorçage est une méthode du vérificateur (`verifierAmorcage`) appelée par `AmorcageSuperadmin`, car il faut la base pour savoir si un compte Direction existe ; le vérificateur, lui, tourne avant le contexte.
- **Profil ADMIN et paramètres** : le CDC réserve tout « Paramètres et accès » à « la Direction (ou un administrateur qu'elle désigne) » et le paramétrage d'entreprise « à l'administrateur » (§5.7) : ADMIN garde TOUT sur `parametres.seuils`, comme prévu par D9.
- **Un profil que l'on porte ne se modifie pas** (extension d'« un compte ne modifie pas ses propres droits ») : la Directrice ne peut donc modifier ni DIRECTION ni ADMIN ; un second compte DIRECTION le peut.
- **DIRECTION lit l'écran des comptes** (LECTURE partout, CDC §13.1) mais ne crée ni ne modifie sans ADMIN.
- **Commits regroupés** (§2). Accepté le 02/12, comme les exceptions de niveau (§0.3) et l'extension « un profil que l'on porte ne se modifie pas ».

## 7. Exploitation

Annexe 1g de `docs/exploitation/basculement-v3.md` : ChangeUnits et rapports attendus, contrôle `comptes-apres-v3.txt`, confirmation des adresses du front et de l'API pour le cookie `SameSite=Strict` (même domaine principal, HTTPS ; sinon le signaler sans rien changer), vérification de connexion, procédure de retour arrière propre à 1g (`retour-arriere-1g.txt`). Tous les utilisateurs devront se reconnecter après la bascule.

## 8. Questions et ce qui reste

**Décisions du 02/12 (point d'arrêt 2 validé)** :
- 90 routes de saisie retirées à la Directrice : acceptées (les 3 routes d'alertes Terrain lui sont rendues, §0.1) ;
- saisie des référentiels en développement : un second compte de développement (EXTERNE, avec date de fin) reçoit les profils des modules ; mode d'emploi dans `CLAUDE.md` (« Compte de développement ») ;
- double authentification : rien en 1g ;
- écarts 1 à 6 acceptés, le 5 sous condition (§6).

**Questions posées au point d'arrêt 2 (tranchées)** :
1. Valider les 6 écarts proposés (§6).
2. Saisie des référentiels pendant le développement (sites clients, fiches du Personnel) : la Directrice ne la fait plus (§0.1). Option recommandée : un second compte de développement, à qui la Directrice attribue le profil du module concerné ; rien à changer dans le code.
3. Double authentification : l'étape existe mais reste désactivée jusqu'à 1k (Q3, fournisseur SMS) ; aucune action en 1g.

**Ce qui reste après la phase F** :
- **revue des profils `MIGRE-*` après la bascule**, pour les remplacer par les profils standard du CDC : plusieurs reproduisent des accès trop larges (le magasinier voit CA_SITES et PRIX_ACHAT). Rapport de la ChangeUnit `0028` (`0028-revue-profils-migres`, renvoyé par le prestataire) : pour chaque profil, ses comptes, ses droits sensibles, le profil standard le plus proche (`ProfilStandardLePlusProche`) et les droits en trop ou en moins ; sur le jeu de test : `build/rapports-1g/revue-profils-migres.txt` ;
- création automatique du compte agent (`EmployeCree`, 1m) ; double authentification active (1k) ;
- remplacement de `DossierEmployeResumeDto` ; rapprochement complet des comptes avec les fiches (1d) ;
- périmètre appliqué aux pièces des modules (dans leur lot) ;
- paramètres métier ouverts au niveau TOUT de leur module (§13.4).

**Phase F (écrans)** : faite, voir §10.

## 9. Commits et suite complète

| Dépôt | Commit | Contenu |
|---|---|---|
| backend | `f5064c2` | B0 : contrat OpenAPI exporté, décisions d'avant 1g figées |
| backend | `c40947a` | B1 à B12 : code et tests |
| backend | commit de ce compte rendu | B13 et B14 : `CLAUDE.md`, annexe 1g de `basculement-v3.md`, écarts dans `lot-1-conception.md`, ce compte rendu |
| front | `71bc410`, `a748b04` | J1 à J3 (point d'arrêt 1) |

**Suite complète du backend, sur `c40947a`** : **1 165 tests, 0 échec, 0 ignoré** (`./gradlew test`, seule sur la machine, 15 min). En 1c : 1 169. Solde : les tests des classes supprimées (anciens comptes, leurs dépôts et leur contrôleur, claim `modules`, ancien `Droits`, tranche de `LoginController`) sont partis, ceux de 1g sont arrivés.

Le contrat OpenAPI régénéré est dans `../pointage-agents/openapi/pointic-api.json` (non commité côté front : il le sera avec le client généré, étape F1).

Rien n'est poussé.

**Après le point d'arrêt 2** : `9a303b7` (V1 à V3 : alertes escaladées rendues à la Direction, ChangeUnit `0027` ; écriture des absences sous SAISIE `rh.absences` ; ChangeUnit `0028` de revue des `MIGRE-*`), suite complète **1 174 tests, 0 échec** ; `912f4bf` (V4 : décisions du point d'arrêt 2, compte de développement, springdoc en JSON).

## 10. Phase F : écrans (front)

### 10.1 Étapes

| Étape | Contenu |
|---|---|
| F1 | Client généré `ng-openapi-gen` (`npm run api:generate`, `ng-openapi-gen.json`) depuis `openapi/pointic-api.json` (contrat exporté par `ContratOpenApiExportIT`, B0/B14), limité aux tags `comptes`, `profils`, `moi`, `journal-acces`, `login-controller`, dans `src/app/api/` (jamais modifié à la main, exclu du lint). Les anciens services garderont leurs appels écrits à la main jusqu'à leur lot. |
| F2 | `LoginService` : jeton d'accès **en mémoire** (plus rien dans `localStorage`), cookie `pointic_rt` envoyé sur `/api/login/**` (`withCredentials`), `reprendreSession()` au démarrage (`provideAppInitializer`), un seul `rafraichir()` pour des appels simultanés, `deconnecter()` (révocation serveur). `AuthInterceptor` : jeton sur `/api/**` sauf connexion, rafraîchissement, déconnexion et pointage public ; 401 → un rafraîchissement puis rejeu, sinon retour à l'accueil ; 403 `COMPTE_DESACTIVE` → fermeture ; 403 `ACCES_REFUSE` → message. WebSocket : jeton courant lu au `CONNECT`. |
| F3 | `DroitsService` (`GET /api/moi/droits`, seule source des droits) : `peut(cle, niveau)`, joker `module.*`, `peutUnParmi`, `sensible`, identité du compte, délai d'inactivité. `module.guard` (plus long préfixe de route → sous-rubrique, LECTURE minimale), barre latérale, permissions des congés et des bons, écrans de paramètres datés (`parametres.seuils` SAISIE) : **plus aucun rôle** (`roles.constants`, `admin.service`, `JwtPayload`, écran « gestion des privilèges » supprimés). |
| F4 | `InactiviteService` : activité (souris, clavier, toucher, défilement), vérification chaque minute contre l'horloge, fermeture avec message après `securite.session.inactiviteMinutes` (30). |
| F5 | Paramètres et accès › **Comptes** (liste, création depuis une fiche sans compte ou EXTERNE daté, profils et périmètre, désactivation motivée, réactivation, mot de passe provisoire), **Profils et droits** (matrice profil × rubrique, « Détail n/N », sous-rubriques dépliables, lecture seule pour les sous-rubriques « lecture pure », droits sensibles cochés un par un, aperçu du menu), **Journal des accès** (lecture seule, filtres événement et dates, pagination, échecs et refus en rouge). Les refus du serveur (`RESERVE_DIRECTION`, `AUTO_MODIFICATION`, `DERNIERE_DIRECTION`, `CONFLIT_VERSION`) sont affichés tels quels. |
| F6 | Composant commun `app-champ-masque` (`shared/champ-masque`) : « — masqué » pour un champ listé dans `_masques`, sinon la valeur. Posé sur le salaire de base (liste de la grille), le prix d'achat (liste et fiche produit, fiche chantier) et le coût courant (valorisation). Formulaire de la grille : salaire masqué → champ désactivé, donc absent du `PUT`, valeur conservée par le serveur (C2). Aucune autre logique côté front. |
| F7 | Parcours e2e (§10.3) ; jeu de départ du backend déjà prêt depuis B5 (`E2eComptesSeed`). |
| F8 | Ce compte rendu, les deux `CLAUDE.md`, `docs/tests/e2e.md` du front. |

### 10.2 Corrections faites pendant la phase F

- **Intercepteur, changement de mot de passe** : `POST /api/login/change-password` partait sans la reprise sur 401. Un jeton expiré pendant la saisie (15 min) faisait échouer le changement. Il passe désormais par le même rafraîchissement puis rejeu que les autres routes (test ajouté dans `auth.interceptor.spec.ts`).
- **e2e, même site** : l'API d'essai était appelée sur `localhost:8089` depuis un front servi sur `127.0.0.1:4300`, donc depuis un autre site : le navigateur n'envoyait pas le cookie `SameSite=Strict` et chaque rechargement perdait la session. L'API d'essai est appelée sur `127.0.0.1:8089` (`environment.e2e.ts`, `e2e/outils/environnement.cjs`). C'est la même contrainte que celle de la prod (annexe 1g de `basculement-v3.md`).
- **`npm run lint:modifies` sous Windows** : au-delà d'une centaine de fichiers, la ligne de commande passée à `cmd.exe` dépassait 8 191 caractères. ESLint est désormais lancé par Node sans shell. Le client généré `src/app/api/**` est exclu d'ESLint.
- **Lint strict des fichiers touchés** : 55 problèmes anciens corrigés dans 15 fichiers touchés par 1g (labels associés à leurs champs, `any` typés, `Infinity` de Lucide importé sous un alias, accessibilité clavier du kanban des bons).
- **Specs Jest** : 12 suites réécrites sur les nouveaux services (plus de rôles, de `decodeToken` ni de `localStorage`), 2 créées (`droits.service`, `inactivite.service`), plus celle du composant de masquage.

### 10.3 Parcours e2e

| Fichier | Vérifie |
|---|---|
| `comptes-profils.spec.ts` | la Directrice crée un compte depuis la fiche sans compte et lui attribue `E2E-LIMITE` (201) ; un ADMIN désigné qui coche DIRECTION reçoit 403 `RESERVE_DIRECTION`, le message est affiché et rien ne change ; la matrice affiche DIRECTION et ADMIN, l'aperçu du menu d'`E2E-LIMITE` et PRIX_ACHAT non coché |
| `masquage.spec.ts` | sans PRIX_ACHAT, la réponse du serveur porte `prixUnitaire: null` et `_masques`, l'écran affiche « — masqué » ; la Directrice voit 1 000 FCFA |
| `session.spec.ts` | aucun JWT dans le stockage du navigateur, un rechargement reprend la session par le cookie ; deux onglets rechargés en même temps restent connectés (grâce de 30 s, tous les rafraîchissements à 200) ; 31 min sans activité (`page.clock`) : déconnexion serveur, message, espace admin refusé ensuite |
| `journal-acces.spec.ts` | une connexion échouée figure au journal, avec l'identifiant **masqué** (`l*****@…`, jamais en clair) ; sans `parametres.journaux`, ni menu ni écran |

Parcours existants portés : `COMPTES.superadmin` devient `COMPTES.directrice` (les validations de bons et d'inventaires restent à la Directrice : TOUT / VALIDATION de DIRECTION) ; `connexion.spec.ts` vérifie désormais l'absence de jeton dans `localStorage`.

**Alerte escaladée traitée par la Directrice** : pas de parcours e2e, le jeu d'essai n'ayant aucune donnée Terrain (site avec GPS, affectations, alertes). La couverture reste celle du backend (`MigrationDirectriceIT`, `DecisionsDirectionMigrationIT`, ChangeUnit `0027`), comme prévu au plan.

### 10.4 Contrats d'API

Aucun changement côté backend pendant la phase F : le front consomme les contrats du §5.

### 10.5 Écarts avec le plan

- **Désactivation d'un profil sans motif** : l'API `POST /api/parametres/profils/{id}/desactiver` ne prend pas de motif (contrairement aux comptes) ; l'écran demande une simple confirmation (nombre de comptes concernés affiché). La désactivation reste tracée au journal des accès.
- **Masquage** : appliqué aux écrans cités au plan (salaire de la grille, prix d'achat) et au coût courant. Les autres champs `@Sensible` (bulletins, déclarations, RIB, IPRES/CSS, marges, données de santé) s'affichent vides sans le droit, sans la mention « — masqué » : à poser écran par écran dans leurs lots, le composant étant prêt.

### 10.6 Mesures

| Mesure | Résultat (09/12/2026) |
|---|---|
| `npm run e2e` (front, backend profil e2e) | **28 parcours verts, 3 fois de suite** (18 de 1c, portés sur les comptes 1g, + 10 nouveaux dans 4 fichiers) |
| `npm run test:ci` (Jest) | **45 suites, 400 tests, 0 échec** (320 au point d'arrêt 1 ; `sidebar` et `super-admin-login` réintégrées à la CI) |
| `ng build` | vert |
| `npm run lint:modifies` | vert (158 fichiers touchés depuis `refonte/v3`, client généré exclu) |
| `./gradlew test` (backend, sur `912f4bf` + documentation) | **1 174 tests, 0 échec, 0 ignoré** (11 min ; un premier lancement a échoué en bloc, Docker Desktop arrêté, sans lien avec le code) |

**Commits de la phase F (front)** : `ac2ee46` (F1), `03bd442` (F2 à F6), `af31eb7` (F7, F8). Backend : commit de ce compte rendu. **Rien n'est fusionné ni poussé.**

### 10.7 Écrans à retester (recette)

Connexion et déconnexion ; rechargement de page (session conservée) ; deux onglets ; 30 min d'inactivité ; changement de mot de passe à la première connexion ; Paramètres et accès › Comptes, Profils, Journal des accès ; menu d'un compte limité ; prix d'achat et salaire masqués pour un compte sans le droit ; écrans datés (congés, escalade, valorisation) en saisie avec `parametres.seuils`.

## Annexe A. Les 90 routes que la Directrice ne fait plus (saisie courante, CDC §13)

Autorisées au super-admin avant 1g, refusées à DIRECTION + ADMIN après. Aucune n'est une lecture ni une décision. Acceptées le 02/12. Les 3 routes d'alertes Terrain en sont sorties (CDC §6.4) ; le prix de vente et la méthode de valorisation y restent (CDC §9.7 : tarifs fixés par le Commercial).

- `DELETE /api/developpement-rh/formations/besoins/{id}`
- `DELETE /api/developpement-rh/formations/sessions/{sessionId}`
- `DELETE /api/developpement-rh/formations/{id}`
- `DELETE /api/developpement-rh/sanctions/{id}`
- `DELETE /api/employe-complet/by-agent/{agentId}`
- `DELETE /api/employe-complet/{id}/contrat`
- `DELETE /api/gestion-personnel/contrats/{id}`
- `DELETE /api/gestion-personnel/contrats/{id}/fichier`
- `DELETE /api/gestion-personnel/employes/{id}`
- `DELETE /api/paie/declarations-sociales/{id}`
- `DELETE /api/paie/grille-salariale/{id}`
- `DELETE /api/production-chimie/controle-qualite/grilles/{id}`
- `DELETE /api/production-chimie/formats-conditionnement/{id}`
- `DELETE /api/production-chimie/formulations/{id}`
- `DELETE /api/production-chimie/stock-chimie/matieres-premieres/{id}`
- `DELETE /api/production-chimie/stock-chimie/matieres-premieres/{id}/fiche-securite`
- `DELETE /api/stock/plafonds/{id}`
- `DELETE /api/temps-presences/absences/{id}`
- `DELETE /api/terrain/controles-terrain/grilles/{id}`
- `DELETE /api/terrain/interventions/{id}`
- `DELETE /api/terrain/materiel/{id}`
- `DELETE /api/terrain/phytosanitaire/applications/{id}`
- `DELETE /api/terrain/phytosanitaire/produits/{id}`
- `DELETE /api/terrain/sites-clients/{id}`
- `PATCH /api/stock/produits/{id}/prix-vente`
- `PATCH /api/stock/produits/{id}/valorisation`
- `POST /api/developpement-rh/formations`
- `POST /api/developpement-rh/formations/besoins`
- `POST /api/developpement-rh/formations/sessions/{sessionId}/evaluations`
- `POST /api/developpement-rh/formations/sessions/{sessionId}/participants`
- `POST /api/developpement-rh/formations/{formationId}/sessions`
- `POST /api/developpement-rh/sanctions`
- `POST /api/employe-complet/employe`
- `POST /api/employe-complet/import-excel`
- `POST /api/gestion-personnel/contrats`
- `POST /api/gestion-personnel/contrats/{id}/avenants`
- `POST /api/gestion-personnel/contrats/{id}/renouveler`
- `POST /api/gestion-personnel/employes`
- `POST /api/gestion-personnel/employes/bulk`
- `POST /api/paie/declarations-sociales`
- `POST /api/paie/grille-salariale`
- `POST /api/production-chimie/controle-qualite/controles`
- `POST /api/production-chimie/controle-qualite/grilles`
- `POST /api/production-chimie/formats-conditionnement`
- `POST /api/production-chimie/formulations`
- `POST /api/production-chimie/formulations/{id}/versions/{numero}/restaurer`
- `POST /api/production-chimie/stock-chimie/matieres-premieres`
- `POST /api/production-chimie/stock-chimie/mouvements/ajustement`
- `POST /api/production-chimie/stock-chimie/mouvements/reception`
- `POST /api/stock/plafonds`
- `POST /api/temps-presences/absences`
- `POST /api/temps-presences/absences/{id}/justificatif`
- `POST /api/terrain/controles-terrain`
- `POST /api/terrain/controles-terrain/grilles`
- `POST /api/terrain/interventions`
- `POST /api/terrain/materiel`
- `POST /api/terrain/materiel/maintenance-programmee`
- `POST /api/terrain/materiel/{materielId}/affecter`
- `POST /api/terrain/materiel/{materielId}/maintenance`
- `POST /api/terrain/materiel/{materielId}/panne`
- `POST /api/terrain/phytosanitaire/applications`
- `POST /api/terrain/phytosanitaire/produits`
- `POST /api/terrain/sites-clients`
- `PUT /api/developpement-rh/formations/besoins/{id}`
- `PUT /api/developpement-rh/formations/besoins/{id}/statut`
- `PUT /api/developpement-rh/formations/participations/{participationId}/completion`
- `PUT /api/developpement-rh/formations/participations/{participationId}/presence`
- `PUT /api/developpement-rh/formations/sessions/{sessionId}`
- `PUT /api/developpement-rh/formations/{id}`
- `PUT /api/developpement-rh/sanctions/{id}`
- `PUT /api/developpement-rh/sanctions/{id}/statut`
- `PUT /api/employe-complet/complet/{agentId}`
- `PUT /api/gestion-personnel/contrats/{id}`
- `PUT /api/gestion-personnel/contrats/{id}/resilier`
- `PUT /api/gestion-personnel/employes/{id}`
- `PUT /api/gestion-personnel/employes/{id}/statut`
- `PUT /api/paie/declarations-sociales/{id}/transmettre`
- `PUT /api/paie/grille-salariale/{id}`
- `PUT /api/production-chimie/controle-qualite/grilles/{id}`
- `PUT /api/production-chimie/formats-conditionnement/{id}`
- `PUT /api/production-chimie/formulations/{id}`
- `PUT /api/production-chimie/stock-chimie/matieres-premieres/{id}`
- `PUT /api/stock/plafonds/{id}`
- `PUT /api/temps-presences/absences/{id}`
- `PUT /api/terrain/controles-terrain/grilles/{id}`
- `PUT /api/terrain/interventions/{id}`
- `PUT /api/terrain/materiel/{id}`
- `PUT /api/terrain/phytosanitaire/applications/{id}`
- `PUT /api/terrain/phytosanitaire/produits/{id}`
- `PUT /api/terrain/sites-clients/{id}`  
